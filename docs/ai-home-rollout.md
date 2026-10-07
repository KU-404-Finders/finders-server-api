# 홈서버 AI 기능 반영 준비

운영 AI 활성화 전 설정·데이터 이전·복구 절차다.
기본 `docker-compose.home.yml`과 CI는 AI 서비스를 활성화하지 않는다.

## 현재 배포와 새 기능의 차이

- 현재 `main` 푸시는 `deploy.yml`을 통해 Java 이미지를 빌드하고 홈서버에 자동 배포한다.
  단순 소스 보관이 아니다. 검토 브랜치 푸시와 `main` 병합은 구분해야 한다.
- 현재 운영 Compose는 PostgreSQL 17 Alpine, Redis, Java 서버와 기존 DB 볼륨·uploads를 사용한다.
  `prod` 프로필만 적용하며 AI 컨테이너·pgvector 설치·모델 캐시는 준비하지 않는다.
- 새 `docker-compose.home.ai.yml`은 두 파일을 **명시적으로 함께 지정했을 때만** 적용되는
  준비용 override다. 단독 실행용이 아니며 기존 배포 workflow가 자동으로 읽지 않는다.
- 공통 설정의 `spring.flyway.enabled=false`는 Flyway 의존성 추가만으로 기존 DB에
  기본 자동 마이그레이션이 실행되는 것을 막는다. `prod`만 사용하면 AI worker와 feature
  schema bootstrap은 꺼져 있다. `features`를 추가하면 별도 bootstrap이 실행된다.
- `features` 없는 상태에서도 기존 위치 추천은 유지된다. AI 기능을 사용하려면 Python
  파일뿐 아니라 Java 연동·저장소·마이그레이션·설정과 Android 응답 처리가 함께 필요하다.

## 활성화 전에 반드시 합의할 배포 흐름

**현재 자동 배포를 그대로 둔 채 이 override를 운영에 먼저 활성화하면 안 된다.**
다음 `main` 배포가 기본 Compose만 다시 적용해 `prod,features`를 `prod`로 바꾸고,
DB 이미지도 일반 Alpine 이미지로 되돌릴 수 있다. pgvector 데이터가 생긴 뒤 이런
이미지 전환은 단순 기능 비활성화가 아니다.

운영 담당자와 아래 배포 변경을 함께 검토해야 한다.

1. AI 이미지의 별도 빌드·배포 담당과 고정 태그/digest를 정한다. 현 CI는 Java 이미지뿐이다.
2. 승인된 override와 설정을 `/home/hyungyu/services/finders`에 지속적으로 배치하고,
   이후의 모든 `config`·`pull`·`up`·상태 확인이 동일한 두 Compose 파일과 환경 파일을
   읽도록 배포 경로를 함께 수정한다. 실제 운영의 Compose project 이름도 유지한다.
3. Java/AI 이미지·pgvector 이미지·모델 및 처리 버전을 함께 기록한다. Java 이미지만
   이전 버전으로 돌리는 현재 rollback은 DB/AI 롤백을 대신하지 못한다.
4. AI 활성화 이후에도 평상시 배포가 운영 설정·DB 이미지·볼륨을 바꾸지 않는지 staging에서 확인한다.

## DB·스토리지 사전 조사와 백업

승인된 점검 시간에 운영 담당자가 다음을 확인한다. 실제 운영 DB/확장/디스크 상태는
현재 작업에서 조회하지 않았으므로 이미 준비됐다고 가정하지 않는다.

- PostgreSQL 서버/클라이언트 주요 버전이 17인지, CPU 아키텍처, 현재 이미지 digest,
  locale/collation, 데이터 디렉터리 및 사용자/스키마 소유자를 기록한다.
- 기존 named volume `finders-postgres-data`와 `/var/lib/postgresql/data` 마운트를 보존한다.
  `down -v`, 볼륨 삭제, DB 초기화는 사용하지 않는다.
- `pg_dump -Fc` 전체 앱 DB, `pg_dumpall --globals-only` 역할, uploads 디렉터리,
  `.env`·`.deploy.env`·Compose·현재 이미지 참조를 접근 제한된 별도 백업 위치에 보관한다.
  dump 완료 시각과 파일 체크섬을 기록한다. 비밀번호·백업·사용자 사진은 Git에 넣지 않는다.
- 트래픽/쓰기 중지 구간을 정해 DB와 uploads 백업의 일관성을 확보한다. 복원한 별도 DB에서
  게시글/회원/채팅 등 기존 테이블 행 수와 첨부 파일 대응을 검증한 다음 운영 전환을 승인한다.
- 기존 `flyway_feature_schema_history`, `item_search_documents`,
  `item_feature_generation_seq`, 같은 이름의 함수·트리거 유무를 조사한다.
  수동 feature 테이블이 있는데 이 전용 이력이 없다면 V1을 실행하지 말고 상태에 맞는
  별도 도입 migration을 검토한다. 기존 migration을 수정해 checksum을 맞추지 않는다.
- 현재 앱이 쓰는 DB 이름은 home Compose에서 `finders_db`로 고정되어 있다. 다른 DB로
  임의 변경하지 말고 실제 `.env` 및 JDBC 설정과 일치하는지 확인한다.

읽기 전용 조사 예시:

```sql
SELECT current_database(), current_user, version();
SHOW server_encoding;
SHOW lc_collate;
SHOW lc_ctype;
SELECT name, default_version, installed_version
FROM pg_available_extensions WHERE name = 'vector';
SELECT to_regclass('public.flyway_feature_schema_history'),
       to_regclass('public.item_search_documents'),
       to_regclass('public.item_feature_generation_seq');
```

### PostgreSQL 17에 pgvector 설치

로컬 테스트 이미지는 `pgvector/pgvector:0.8.2-pg17-bookworm`이었다. 이것이 기존
`postgres:17-alpine` 운영 볼륨에 검증 없이 교체해도 된다는 뜻은 아니다.
Alpine musl과 Debian glibc의 locale/collation 차이, 파일 소유권, 기존 확장 및 이미지
아키텍처를 복원한 staging 환경에서 확인한다. 필요하면 기존 OS 계열에 pgvector를
추가한 PG17 이미지를 별도 준비하거나, 논리 dump/restore 방식의 전환을 승인받는다.
콜레이션 경고가 있으면 원인과 필요한 reindex 범위를 검토하고 단순히 경고만 숨기지 않는다.

검증한 **정확한 PG17 이미지 참조**를 `FINDERS_PGVECTOR_IMAGE`에 명시한다.
예시 파일에 자동 기본값을 두지 않았다. V1은 `CREATE EXTENSION IF NOT EXISTS vector`를
포함하므로 권한이 부족하면 DBA가 승인 후 먼저 확장을 설치해야 한다. 앱 migration
계정은 기존 게시글 테이블에 trigger를 생성하고 feature 테이블·함수·sequence를
관리할 권한이 필요하다. 필요 이상의 운영 권한을 자동 부여하지 않는다.

## AI 이미지·모델 캐시 준비

AI build context는 저장소의 `./ai-service`다. 루트 Dockerfile은 Java 전용이므로
Python 코드를 루트 이미지에 넣거나 현재 CI가 AI도 빌드한다고 가정하지 않는다.

```sh
# 검토한 저장소에서만 실행하는 별도 이미지 빌드 예시.
# FINDERS_AI_IMAGE를 승인된 불변 태그로 먼저 지정해야 한다.
docker build --tag "${FINDERS_AI_IMAGE:?승인된 AI 이미지 태그 필요}" ./ai-service
```

이 명령은 모델 가중치를 포함하지 않는다. build host와 홈서버 아키텍처가 다르면 해당
Linux 아키텍처용 빌드를 별도로 검증한다. 로컬에 빌드한 이미지는 자동으로 홈서버에
전달되지 않는다. 승인된 registry 배포 또는 이미지 전달 방법을 운영 담당자가 정한다.
현 CI는 AI 이미지를 생성·배포하지 않는다. 운영 APP_HOME에 AI 소스가 없다면
`up --build`를 쓰지 않고 사전에 전달한 이미지로 `up --no-build`를 사용한다.

| 구성 | 고정 값 |
| --- | --- |
| 텍스트 | `fastino/gliner2-multi-v1` |
| 텍스트 revision | `ce747d79a8e362d3dee0b0b26d1201f7f1a8615a` |
| 텍스트 정규화 | `gliner-campus-v3` |
| 이미지 | `facebook/dinov2-base` |
| 이미지 revision | `f9e44c814b77203eaa57a6bdbbd535f21ede1415` |
| 이미지 처리 | `dinov2-exif-rgb-bit224-cls-l2-v1`, 768차원 |
| 실행 | Python 3.12, CPU PyTorch 2.8.0, 한 Uvicorn worker |

모델과 전처리 라이브러리 세부 버전은 `ai-service/requirements*.txt`와 README를 따른다.
이 Dockerfile은 CPU wheel을 설치한다. GPU를 사용하려면 이미지와 장치 제공을 별도
설계·검증해야 하며 `MODEL_DEVICE=cuda`만 설정하면 안 된다.

- 고정 revision의 사전학습 가중치를 운영 담당자가 승인된 경로에 별도로 준비한다.
- `FINDERS_AI_TEXT_CACHE_DIR` 아래에는 `models--fastino--gliner2-multi-v1`,
  `FINDERS_AI_IMAGE_CACHE_DIR` 아래에는 `models--facebook--dinov2-base`가 있어야 한다.
  각 모델의 `blobs`와 `snapshots/<revision>` 및 상대 심볼릭 링크를 함께 보존한다.
  두 모델이 하나의 Hub cache에 있다면 두 설정에 같은 경로를 사용해도 된다.
- 경로는 절대 경로·기존 디렉터리여야 하며 AI 사용자 UID10001이 읽을 수 있어야 한다.
  없는 경로를 빈 폴더로 자동 생성하지 않는다. 캐시는 읽기 전용 bind mount이며,
  컨테이너 재생성 후에도 호스트에 보존된다. Git과 이미지에 가중치를 넣지 않는다.
- AI 컨테이너는 별도 `internal: true` 네트워크에서 Java 서버와만 연결하며 host port와
  proxy router를 만들지 않는다. offline/local-files-only로 외부 추론·자동 다운로드를 막는다.
- CPU thread 수와 memory/disk 여유, cold start 및 API 추론 시간은 홈서버에서 측정한다.
  Java 요청 timeout 120초와 worker lease 900초를 무작정 늘리지 않는다.

## 설정 합성 검토

`.env.ai.example`을 `.env.ai`로 복사한 뒤 빈 필수 항목을 채운다. 기존 `.env`를
덮어쓰지 않는다. `.env.ai`는 Git에서 제외한다. 예시에는 운영 비밀번호가 없다.
다음은 서비스를 시작하거나 DB를 변경하지 않는 구성 검증 명령이다.

```sh
# 저장소 루트에서 검토할 때. .deploy.env는 승인된 Java 이미지 참조를 담는다.
docker compose --env-file .env --env-file .deploy.env --env-file .env.ai \
  -f docker-compose.home.yml -f docker-compose.home.ai.yml config --quiet
```

실제 홈서버 APP_HOME에서는 기존 파일 이름이 `compose.yaml`이므로 첫 `-f` 이름을
맞춘다. 배포 경로의 원래 project 이름도 유지한다. `config` 전체 출력에는 환경 값이
들어갈 수 있으므로 공개 게시하거나 Git에 저장하지 않는다.

검토할 최종 항목:

- DB image만 승인된 PG17+pgvector 참조로 바뀌며 기존 볼륨명/경로/DB credentials 유지.
- Java는 기존 이미지·UID/GID·uploads·proxy·DB/Redis 연결을 유지하고 `prod,features`로 전환.
- 업로드 public URL은 `https://finders.hyungyu.dev/uploads`를 유지한다.
  `localhost:18080` URL의 로컬 더미 DB와 사진을 운영 DB로 이식하지 않는다.
  안전한 이미지 읽기는 관리되는 UUID 경로와 설정 URL prefix가 일치해야 한다.
- AI 이미지가 준비되어 있고, 실제 cache snapshot을 읽을 수 있으며 외부 ports가 없다.
- 기본 feature batch는 1이다. 초기 부하를 관찰한 뒤에만 조정한다.

## 승인 후 staging 검증과 운영 전환

1. 백업 복원·pgvector 이미지·새 배포 흐름까지 staging에서 확인한 뒤 운영 승인을 받는다.
2. `features` 활성화 시 `FeatureSchemaBootstrap`이 기존 JPA 테이블 준비 후 전용 Flyway
   history `flyway_feature_schema_history`를 baseline 0으로 만들고 V1/V2를 적용한다.
   앱 전체 기존 스키마를 Flyway로 전환하는 작업은 아니다. 기존 `ddl-auto:update`는 유지된다.
3. `GET /health/ready`가 두 모델 모두 준비됨을 확인한다. Java `/actuator/health`만으로
   AI 준비가 확인되지는 않는다. AI가 실패해도 API/위치 추천은 기동할 수 있도록
   Compose는 AI `service_started`만 기다린다.
4. staging 테스트 글로 JSONB 태그·768차원/유한/L2 이미지, 사진 없음, 한 모달리티 실패,
   수정/삭제 경합, 반대 유형 추천 점수 및 AI 비활성화 시 기존 기능을 확인한다.
5. 운영의 기존 업로드 파일을 로컬 저장소 읽기 경로로 읽을 수 있는지 승인된 테스트 글로
   확인한다. Java Alpine의 안전한 파일 읽기도 실제 홈서버 아키텍처에서 검증한다.
6. `flyway_feature_schema_history` 적용 성공, feature 실패/재시도, outbox 전달 지연,
   match queue와 DB connection, CPU/메모리를 관찰하며 운영 전환한다.

## 기존 글 재처리와 버전 변경

마이그레이션은 기존 전체 게시글을 자동으로 큐에 넣지 않는다. 새 글·관련 수정은
DB trigger로 처리되며, 과거 글은 승인된 게시글 유형과 ID 목록·배치 크기가 있어야 한다.
`request_item_features('LOST', 승인된_ID)` 또는 `FOUND`의 명시적 호출만 사용한다.
이 호출은 텍스트와 이미지를 다시 처리하므로 처리 비용과 일시적인 위치-only 추천을
예상해야 한다. 전체 테이블을 순회하는 재처리 명령을 기본 배포에 넣지 않는다.

완료한 feature 한 건이 여러 반대 유형 글의 추천 갱신을 만들 수 있다. 현재 매칭 큐는
최대 8 worker, 대기 100개이고 outbox 재시도도 제한된다. 소량씩 처리하고
`feature_refresh_error`/attempts와 실제 추천 완료를 확인한다. ACK는 작업 등록 성공이며
모든 추천 계산 완료를 뜻하지 않는다. 실패 횟수를 무조건 초기화하는 반복 실행은 피한다.

모델·revision·라벨 schema·정규화·이미지 전처리 버전을 바꾸면 Java/Python을 같이 맞춘다.
버전이 다른 과거 feature는 비교에서 제외되고 캐시 namespace도 바뀐다. 호환되지 않는
벡터/태그를 섞지 않는다. 이전 버전 재처리는 별도 승인이 필요하다.
로컬 더미 데이터와 시연용 도구는 운영에 사용하지 않는다.

## 복구

- 먼저 새 처리/배포를 중지하고 쓰기 중지 또는 서비스 유지 범위를 결정한다.
- AI worker를 끌 때는 승인된 합성 설정에서 `prod`로 되돌리되 **pgvector가 설치된 DB
  이미지와 기존 볼륨은 유지**한다. 기존 기본 Compose를 그대로 `up`하는 방식으로
  DB 이미지를 되돌리지 않는다. DB trigger와 처리 대기는 남을 수 있으므로 상태를 기록한다.
- 알려진 호환 Java/AI 이미지로 롤백하고 기존 API를 확인한다. 기존 feature history를
  삭제하거나 이미 적용한 V1/V2를 수정하지 않는다.
- DB 복구가 필요하면 검증한 백업을 별도 DB/볼륨에 복원하고 백업 이후 쓰기와 uploads의
  복구 범위를 합의한 뒤 전환한다. 기존 운영 볼륨을 삭제하지 않는다.
- 현 deploy.yml의 Java 이미지 rollback만으로 위 절차가 자동 실행된다고 간주하지 않는다.

## 배포 검증 항목

운영 DB/확장/마이그레이션 이력, 모델 cache와 자원, 운영 사진 읽기, AI 이미지 전달,
배포 workflow, 신규 글 처리와 재시도를 staging에서 확인한 뒤 운영에 적용한다.
