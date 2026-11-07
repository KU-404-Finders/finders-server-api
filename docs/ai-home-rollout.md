# GHCR 모델 이미지와 홈서버 AI 배포

대상은 Intel N100, Ubuntu, Docker Compose 환경이다. 모델 가중치를 Git에
커밋하거나 별도 압축파일로 전달하지 않는다. GitHub-hosted runner가 고정된 모델을
포함한 `linux/amd64` 이미지를 만들고, 홈서버는 GHCR에서 검증된 이미지만 내려받는다.

## 첫 푸시의 동작과 GitHub 설정

`main` 푸시 시 `deploy.yml`이 Java 이미지와 `publish-ai.yml`의 AI 이미지를 준비한다.
AI 이미지에서는 외부 네트워크와 모델 마운트 없이 실제 API 추론까지 확인한 후 업로드한다.
두 이미지의 digest는 Actions 실행 요약에 표시된다.

**운영 배포는 저장소 Actions 변수 `FINDERS_DEPLOY_ENABLED`가 정확히 `true`일 때만 실행된다.**
변수가 없거나 `false`이면 빌드·검증·GHCR 업로드까지만 실행하고 홈서버에는 접속하지 않는다.
기존 운영 서비스는 그대로 유지된다. 초기 준비 전에는 이 변수를 켜지 않는다.

GitHub 설정:

1. `Settings → Actions → General`에서 Actions와 사용하는 `actions/*`, `docker/*` 액션을
   허용한다. workflow가 `packages: write`를 직접 선언하므로 기본 Workflow permissions를
   광범위한 읽기/쓰기로 바꿀 필요는 없다. 개인 PAT나 Hugging Face 토큰도 필요하지 않다.
2. 새 AI 패키지는 `ghcr.io/ku-404-finders/finders-ai-service`(배포 이미지)와
   `ghcr.io/ku-404-finders/finders-ai-models`(라이브러리·가중치만 담은 베이스)이며 처음에는
   private이다. 같은 저장소의 `GITHUB_TOKEN`으로 게시하고 저장소에 연결한다. 조직 정책이나
   기존 동명 패키지 때문에 권한 오류가 나면 조직 `Packages → 해당 패키지 → Package settings`
   에서 `finders-server-api`의 Actions 접근 권한을 확인한다. 공개로 전환할 필요는 없다.
3. 아래 최초 DB 준비와 복원 검증을 완료한 뒤에만
   `Settings → Secrets and variables → Actions → Variables → New repository variable`
   에서 `FINDERS_DEPLOY_ENABLED=true`를 설정한다. 이는 비밀값이 아닌 배포 스위치다.
4. `Actions → CI/CD Pipeline → Run workflow`, branch `main`, `deploy=true`로 최초 배포한다.
   기본 수동 실행은 `deploy=false`라 이미지 게시만 한다. 이후 `main` 푸시는 스위치가 켜진
   동안 검증된 Java/AI 쌍을 배포한다. 수동 배포도 `main`에서만 허용한다.

설정한 스위치는 이후 main 푸시에도 적용된다. 준비 중이거나 자동 배포를 중지하려면
`false`로 변경한다. GitHub의 수동 실행 버튼은 workflow가 기본 브랜치에 반영된 뒤 생긴다.

참고: [GHCR 인증](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-container-registry),
[패키지 권한](https://docs.github.com/en/packages/learn-github-packages/configuring-a-packages-access-control-and-visibility),
[수동 workflow 실행](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/manually-run-a-workflow).

## 이미지와 모델

| 구성 | 고정 값 |
| --- | --- |
| 텍스트 | `fastino/gliner2-multi-v1` |
| 텍스트 revision | `ce747d79a8e362d3dee0b0b26d1201f7f1a8615a` |
| 텍스트 정규화 | `gliner-campus-v3` |
| 이미지 | `facebook/dinov2-base` |
| 이미지 revision | `f9e44c814b77203eaa57a6bdbbd535f21ede1415` |
| 이미지 처리 | `dinov2-exif-rgb-bit224-cls-l2-v1`, 768차원 |
| 실행 | Python 3.12, CPU PyTorch 2.8.0, Uvicorn worker 1개 |
| 홈서버 기본값 | CPU 스레드 2개, feature 배치 1개 |

AI build context는 `./ai-service`, Docker target은 `bundled`다. 루트 Dockerfile은
Java 전용이다. 이미지의 `/models/hub`에는 원본 사전학습 snapshot, `/models/model-manifest.json`
에는 파일 SHA256·모델 revision·실제 라이브러리 버전, `/models/licenses`에는 라이선스가 있다.
모델 다운로드 레이어는 애플리케이션 코드와 분리되어 `finders-ai-models` 베이스 이미지로 한 번만
게시되고, 코드만 바뀌면 그 위에 애플리케이션 레이어만 다시 올린다. 소스가 바뀌지 않은 푸시는
이전에 검증한 digest를 재사용한다([`ci-ai-image.md`](ci-ai-image.md)).
라이브러리 세부 버전은 `ai-service/requirements*.txt`와 README를 따른다.

다운로드는 이미지 빌드 중에만 허용한다. 실행 시에는 `HF_HUB_OFFLINE=1`,
`TRANSFORMERS_OFFLINE=1`, `MODEL_LOCAL_FILES_ONLY=true`이며 UID 10001로 추론한다.
모델은 이미지 자체에 영속 보관되므로 호스트 캐시 경로, 모델 이메일 전달, 별도 모델 설치가
필요 없다. 이전 `/models/gliner`, `/models/dino` bind mount는 새 overlay에서 제거했다.
모델 캐시를 이미지 경로 위에 다시 마운트하지 않는다.

홈서버는 `internal: true` AI 네트워크를 통해 Java와만 통신한다. 외부 포트와 Traefik
라우터는 만들지 않는다. DB·게시글·사용자 사진·환경 비밀값은 빌드 컨텍스트에 넣지 않는다.

## 최초 운영 전환의 경계

GHCR 업로드만으로 pgvector 설치, DB 마이그레이션, 전체 게시글 재처리가 실행되지는 않는다.
평상시 배포 스크립트는 DB 컨테이너를 변경하거나 재시작하지 않는다.
아래 백업·복원 검증과 **실제 PG17+pgvector 준비는 운영 담당자가 승인한 별도 작업**이다.
자원 사양이 충분하다는 가정은 DB 전환 승인을 대신하지 않는다.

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

## 홈서버에서 한 번 준비할 설정

기존 APP_HOME `/home/hyungyu/services/finders`와 Compose project 이름을 유지한다.
`finders-db`가 승인된 **digest 고정 PG17+pgvector 이미지**로 실행되고,
`finders_db`에 `vector` 확장이 설치된 상태까지 위 절차로 준비한다.
배포 스크립트는 실행 중인 DB 이미지 ID와 승인 digest가 같은지, PG17과 vector가 있는지
검사하며 맞지 않으면 애플리케이션을 변경하기 전에 중단한다.

저장소의 `.env.ai.example`을 APP_HOME의 `.env.ai`로 복사하여 다음을 설정한다.
기존 `.env`와 `.deploy.env`를 덮어쓰지 않는다. `.env.ai` 권한은 `600`으로 둔다.

```dotenv
FINDERS_AI_ROLLOUT_APPROVED=true
FINDERS_PGVECTOR_IMAGE=승인한_이미지_저장소@sha256:승인한_64자리_digest
FINDERS_AI_CPU_THREADS=2
FINDERS_FEATURE_BATCH_SIZE=1
```

`FINDERS_AI_ROLLOUT_APPROVED`는 백업·복원·최초 전환 검토를 마쳤다는 운영 담당자의 표시다.
비밀번호나 토큰이 아니며, 준비 전에는 `false`로 유지한다. Java/AI digest는 배포 작업이
`.deploy.env`에 자동 기록하므로 이 파일에 수동 입력하지 않는다.
기존 DB/JWT/SMTP/업로드 비밀값은 `.env`에 그대로 둔다.

홈서버에서 매번 소스를 빌드하지 않는다. 기존 self-hosted runner의 `linux,finders` 라벨을
그대로 사용한다. 저장소 workflow의 `GITHUB_TOKEN`으로 GHCR에 로그인하고, 검증된 이미지
쌍을 내려받아 배포한다. 별도 SSH 공개·PAT 전달·모델 파일 전송은 기본 경로에 필요 없다.

## 배포와 복구

`deploy.yml`은 Java/AI 두 빌드가 모두 성공한 뒤에만 `scripts/deploy_home.sh`를 실행한다.
스크립트는 같은 홈서버에 대한 중복 실행을 잠그고 다음을 수행한다.

1. 기존 `.env`, 운영 승인, PG17/vector, 승인 DB 이미지와 프로젝트를 확인한다.
2. 후보 `compose.yaml`, `compose.ai.yaml`, 이미지 digest 환경 파일을 별도로 준비한다.
3. 항상 같은 두 Compose 파일과 `.env`, `.env.ai`, release 환경 파일로 구성·이미지를 확인한다.
4. Java와 AI 서비스만 전환한다. 기존 DB·Redis·uploads·볼륨은 재생성하지 않는다.
5. Java health와 두 AI 모델 readiness를 각각 확인한 뒤에만 정상 release 설정을 반영한다.
6. 실패하면 이전 Java/AI 쌍을 복구한다. 최초 AI 도입 실패는 이전 Java와 `prod`/AI 비활성
   설정으로 복구하고 새 AI를 중지한다. 어느 경로에서도 pgvector DB를 일반 PostgreSQL로
   되돌리거나 DB migration을 역실행하지 않는다.

배포 기록과 이전 설정은 APP_HOME의 `.releases`에 보관한다. 배포 이미지 쌍과 실행 결과는
Actions 로그/요약에서 확인한다. 일반 `docker compose up`으로 기본 파일만 적용하면 AI
설정이나 DB 이미지가 되돌아갈 수 있으므로, 새 workflow의 배포 경로를 계속 사용한다.

`features` 활성화 시 `FeatureSchemaBootstrap`이 기존 JPA 테이블 준비 후 전용 Flyway
history `flyway_feature_schema_history`와 V1/V2를 적용한다. 앱 전체 스키마를 Flyway로
바꾸지 않고 기존 `ddl-auto:update`는 유지한다. schema 적용 실패와 AI 준비 실패를 별개로
확인한다. Java health만 통과했다고 AI 준비가 완료된 것은 아니다.

자동 복구는 애플리케이션 이미지 복구이며 운영 DB 복원은 아니다. DB 복구가 필요하면
쓰기를 중지하고 검증된 백업을 별도 DB/볼륨에 복원한 뒤 전환한다. 기존 운영 볼륨을 삭제하거나
적용된 migration을 수정하지 않는다. 기존 글 전체를 자동 재처리하지 않는다.

## 로컬 검증

```sh
# 빠른 단위 테스트: 가중치 다운로드 없음
cd ai-service
python -m pytest -m 'not real_models'
cd ..
python3 -m unittest discover -s scripts/tests -v

# N100용 실제 모델 포함 이미지: 운영 DB와 연결하지 않음
docker build --platform linux/amd64 --target bundled -t finders-ai:check ./ai-service
docker run --name finders-ai-check --network none -d finders-ai:check
docker exec finders-ai-check python /service/scripts/smoke_models.py
docker rm -f finders-ai-check
```

Pull request CI에서는 빠른 테스트만 실행한다. main 게시 workflow는 실제 모델 이미지를
GHCR에 후보로 올린 뒤 그 digest를 내려받아 위 오프라인 API 검증을 돌리고, 통과한 digest에만
배포 태그를 붙인다. 이 테스트는 배포 재현성과
응답 계약을 검증하며, 매칭 정확도나 N100 처리량을 증명하지 않는다.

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
