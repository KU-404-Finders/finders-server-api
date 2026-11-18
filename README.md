# Finders Service

분실·습득물 플랫폼 **Finders** 백엔드 API입니다.  
Spring Boot 멀티 모듈 · 로컬 실행: **JDK 21**, **Docker**(PostgreSQL + Redis).

새 채팅 푸시의 API 계약, Firebase 설정, 재시도 및 실기기 검증은 [푸시 알림 문서](docs/push-notifications.md)를 참고하세요.
DB 기반 사건 저장과 복구 가능한 발송 워커의 opt-in 설정은 [알림 큐 문서](docs/notification-queue.md)에 있습니다.

| 모듈 | 역할 |
|------|------|
| `finder-app` | HTTP API, Security, 실행 진입점 |
| `finder-domain` | 도메인·JPA |
| `finder-common` | DTO, 공통 응답 |
| `finder-external` | Redis, 메일, 스토리지 |

## 빠른 시작

```bash
git clone <repository-url>
cd finders-service

docker compose up -d

cp .env.example .env
# .env 값 설정 (상세: .env.example 주석)

set -a && source .env && set +a   # macOS/Linux. IntelliJ는 Run Configuration에 동일 변수 등록

./gradlew :finder-app:bootRun
```

- 앱: http://localhost:8080  
- API 문서: http://localhost:8080/swagger-ui.html  

## 환경 변수 (요약)

- http://localhost:8080/swagger-ui.html

## 자주 쓰는 Gradle 명령

```bash
# 컴파일만
./gradlew compileJava

# 테스트
./gradlew test

# 실행 가능 JAR 빌드
./gradlew :finder-app:bootJar
```

## 주요 API 경로 (요약)

### 관리자 계정 / 관리자 페이지

최초 ADMIN 계정은 환경변수로 명시적으로 생성하며 기존 로그인 API를 사용합니다.
`/api/v1/admin/**`는 ADMIN 전용입니다. 대시보드 미처리 신고 수, 신고 반려·게시물 삭제·회원 제한,
사용자 검색/제한 해제, 게시물 관리 및 관리자 작업 이력을 지원합니다.
**최초 계정 생성부터 로그인·Postman 테스트·Android 연동까지는 [관리자 README](docs/admin/README.md)를 참고하세요.**

### 게시글 신고 / 사용자 차단

JWT 기반 신고 접수(사진의 5가지 사유), 중복 신고 방지, 본인 신고 내역을 지원합니다.
사용자 차단/해제 및 차단 목록과, 차단에 따른 로그인 게시물 숨김·채팅 제한을 지원합니다.
요청 JSON, Android 연결 지점, 테스트·DB 적용은 [신고·차단 안내](docs/report-block.md)를 참고하세요.

### 실시간 채팅 (WebSocket + STOMP)

회원 간 1:1 채팅, 대화 이력 저장, JWT 인증 및 방 참여자 권한 검사를 지원합니다.
채팅방은 게시물 종류(`FOUND`/`LOST`)·게시물 ID·두 참여자별로 구분됩니다.
기존 Android의 `recipientId` 단독 생성 요청도 게시물 없는 일반 채팅으로 지원합니다.
목록에는 게시물 제목(`roomName`), 마지막 메시지/전송 시각을 반환하고 최신 대화순으로 정렬합니다.
기존 DB는 [게시물별 채팅 전환 SQL](deploy/sql/20261024-post-chat.sql)을 새 백엔드 시작 전에 적용하세요.
메시지의 `unreadCount`(1/0), 읽음 처리 API와 실시간 읽음 알림을 지원합니다.
화면에서 `1`을 숨기려면 프론트에서 읽음 요청과 읽음 토픽 구독을 연결해야 합니다.
REST 방 관리 API와 `/ws/chat` 연결 예시는 [채팅 연동 안내](docs/chat-stomp.md)를 참고하세요.
현재 Android 소스와의 호환 범위와 화면 연결 지점은 [Android 채팅 연동 확인](docs/android-chat-compatibility.md)에 정리했습니다.

인증 없이 호출 가능한 경로는 `SecurityConfig` 기준입니다. 그 외는 **Access Token** (`Authorization: Bearer ...`) 이 필요합니다.

| 메서드 | 경로 | 인증 |
|--------|------|------|
| POST | `/api/v1/auth/email/send` | 불필요 |
| POST | `/api/v1/auth/join` | 불필요 |
| POST | `/api/v1/auth/login` | 불필요 |
| POST | `/api/v1/auth/reissue` | 불필요 |
| DELETE | `/api/v1/auth/withdraw` | 필요 |
| GET | `/api/v1/users/me` | 필요 |
| GET | `/api/v1/found-items` (`buildingName` 선택) | 불필요 |
| GET | `/api/v1/found-items/{id}` | 불필요 |
| GET | `/api/v1/found-items/{id}/matches` | 불필요 |
| GET | `/api/v1/lost-items` | 불필요 |
| GET | `/api/v1/lost-items/{id}` | 불필요 |
| GET | `/api/v1/lost-items/{id}/matches` | 불필요 |
| POST | `/api/v1/found-items`, `/api/v1/lost-items` | 필요 |
| PATCH | `/api/v1/found-items/{id}/status`, `/api/v1/lost-items/{id}/status` | 필요 |

상세 스키마·요청 예시는 Swagger UI를 참고하세요.

### 위치 기반 매칭 (비동기)

등록 API는 **즉시** `FoundItemResponse` / `LostItemResponse`만 반환합니다. 위치 매칭은 트랜잭션 커밋 후 **비동기**로 계산되며, 결과는 Redis에 저장됩니다.

- **매칭 조회:** `GET /api/v1/found-items/{id}/matches`, `GET /api/v1/lost-items/{id}/matches`
  - **202 Accepted** — `data.status` = `CALCULATING` (계산 중, `matches`는 빈 배열)
  - **200 OK** — `data.status` = `COMPLETED`, `data.matches`에 후보 목록 (`locationScore` 0.0~1.0)
  - **503 Service Unavailable** — `data.status` = `FAILED` (서버가 재시도 스케줄링, 잠시 후 GET 재호출)
- 대상: `SEARCHING` 상태인 반대 타입만, 기본 **최대 10건**
- 프론트: 등록 성공 후 matches를 폴링하다가 `COMPLETED`가 되면 목록 표시
- **실내:** 같은 건물·층이면 1.0, 같은 건물만이면 0.7.
- **실외:** 분실물 경로와 습득 좌표 간 최단 거리가 50m 이내일 때만 점수가 부여됩니다(선형 감소).
- **건물명:** `finder-domain/src/main/resources/campus/konkuk_buildings_full_coordinates.json`에 등록된 이름과 정확히 일치해야 합니다.

### 등록 API (multipart)

`POST /api/v1/found-items`, `POST /api/v1/lost-items`는 **multipart/form-data**입니다.

| 파트 이름 | 타입 | 설명 |
|-----------|------|------|
| `request` | Text (JSON) | 등록 본문 |
| `image` | File | 습득물 필수, 분실물 선택 (JPEG/PNG/WEBP, 10MB 이하) |

## 로컬 동작 참고

- **DB 스키마:** JPA `ddl-auto: update` 로 최초 실행 시 테이블이 생성됩니다. 운영 환경에서는 `validate` / `none` 등으로 변경해야 합니다.
- **파일 업로드:** 로컬은 `storage.provider: local` → `./uploads` (Git 제외)입니다. 홈서버 운영(`prod` 프로필)은 `/home/hyungyu/services/finders/uploads`를 컨테이너 `/app/uploads`에 마운트합니다.
- **이메일 미설정:** 서버는 기동될 수 있으나, **이메일 인증 발송 API** 호출 시 `MAIL_*` 설정이 필요합니다.
- **Redis:** 로그인·토큰 재발급·이메일 인증 코드에 사용됩니다. Docker Redis가 떠 있어야 합니다.

## CI/CD (GitHub Actions)

| 워크플로 | 트리거 | 실행 환경 |
|----------|--------|-----------|
| [ci.yml](.github/workflows/ci.yml) | PR, `develop`, `feat/**` | GitHub-hosted — 테스트·JAR 빌드 |
| [deploy.yml](.github/workflows/deploy.yml) | `main` push, 수동 | 테스트·빌드: GitHub-hosted → 배포: **홈서버 Self-Hosted Runner** |

배포는 **SSH 없이** 홈서버 Runner가 GHCR의 commit SHA 이미지를 pull한 뒤 Docker Compose로 실행합니다. 앱은 Traefik을 통해 `https://finders.hyungyu.dev`로만 공개되며, DB·Redis·앱 포트는 호스트에 직접 공개하지 않습니다.

**GitHub 권한:** workflow의 `GITHUB_TOKEN`으로 GHCR에 이미지를 push/pull합니다. 별도 Docker Hub Secret은 사용하지 않습니다.

**홈서버 준비:** `/home/hyungyu/services/finders/.env`에 [`.env.example`](.env.example)를 참고해 비밀값을 수동으로 준비합니다. `docker-compose.home.yml`은 배포 시 `compose.yaml`으로 복사되며, `.env`, `uploads/`, PostgreSQL volume은 보존됩니다.

자세한 절차: [deploy/self-hosted-runner.md](deploy/self-hosted-runner.md)

## Git에 포함되지 않는 것

다음은 저장소에 없으며, 각 개발 환경에서 준비합니다.

- `.env` (비밀값)
- `postgres_data/` (Docker DB 볼륨)
- `uploads/` (로컬 업로드 파일)
- Gmail 앱 비밀번호, 운영용 JWT Secret

팀 내부 채널(슬랙, Notion 등)에서 `MAIL_*` 등을 공유받아 `.env`에 넣으세요.

전체 목록·Redis 등: [.env.example](.env.example)

## API·기능

엔드포인트·요청 형식·에러 코드는 **Swagger UI**를 기준으로 합니다.

- **인증**: 이메일 인증, 가입, 로그인, 토큰 재발급·로그아웃, 탈퇴, 내 정보
- **습득물 / 분실물**: 목록·상세·등록·수정·삭제·상태 변경, 위치 매칭(`/{id}/matches`), 댓글
- **조회**: `GET /api/v1/found-items/**`, `GET /api/v1/lost-items/**` 는 JWT 없이 가능 (댓글·매칭 포함)
- **등록·수정**: `multipart/form-data` — 파트 `request`(JSON), `image`(파일, 형식·용량은 Swagger 참고)
- **업로드 이미지**: http://localhost:8080/uploads/...

## 로컬 참고

- DB: `ddl-auto: update` (운영에서는 변경 필요), 데이터 `./postgres_data`
- 업로드: `./uploads` (Git 제외)
- Git 제외: `.env`, `postgres_data/`, `uploads/`

회원 탈퇴·정지 계정 로그인·동일 이메일 재가입 정책과 토큰 배포 주의사항은 [회원 탈퇴 정책](docs/member-withdrawal.md)을 참고하세요.
