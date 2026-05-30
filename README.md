# Finders Service

분실·습득물 플랫폼 **Finders** 백엔드 API 서버입니다.  
Spring Boot 멀티 모듈 프로젝트이며, 로컬에서는 **Docker(PostgreSQL + Redis)** 와 **JDK 21** 로 실행합니다.

## 모듈 구조

| 모듈 | 역할 |
|------|------|
| `finder-app` | HTTP API, Security, 실행 진입점 (`FindersApplication`) |
| `finder-domain` | 도메인 로직, JPA 엔티티·서비스 |
| `finder-common` | 공통 DTO, API 응답 형식 |
| `finder-external` | Redis, 메일, 파일 스토리지 등 외부 연동 |

## 사전 요구 사항

- **JDK 21**
- **Docker** (Docker Compose v2)
- **Git**

IDE(IntelliJ, VS Code 등)는 선택 사항입니다.

## 빠른 시작

### 1. 저장소 클론

```bash
git clone <repository-url>
cd finders-service
```

### 2. 인프라 실행 (PostgreSQL + Redis)

```bash
docker compose up -d
```

| 서비스 | 호스트 | 비고 |
|--------|--------|------|
| PostgreSQL | `localhost:5432` | DB: `finders_db`, 사용자/비밀번호: `postgres` / `password` |
| Redis | `localhost:6379` | Refresh Token, 이메일 인증 코드 저장 |

데이터는 `./postgres_data` 볼륨에 보존됩니다 (`.gitignore` 대상).

### 3. 환경 변수 설정

```bash
cp .env.example .env
```

`.env` 파일을 열어 필요한 값을 채웁니다.

| 변수 | 필수 여부 | 설명 |
|------|-----------|------|
| `POSTGRES_USER` | 선택 | 기본값 `postgres` (`application.yaml`) |
| `POSTGRES_PASSWORD` | 선택 | 기본값 `password` |
| `JWT_SECRET` | 선택(로컬) | 미설정 시 로컬 전용 기본값 사용. **운영·공유 환경에서는 반드시 변경** |
| `MAIL_USERNAME` | 이메일 API 사용 시 | Gmail 계정 |
| `MAIL_PASSWORD` | 이메일 API 사용 시 | Google **앱 비밀번호** (16자리) |

> Spring Boot는 `.env` 파일을 자동으로 읽지 않습니다. 아래 방법 중 하나로 변수를 적용하세요.

**환경 변수 적용 (macOS / Linux)**

```bash
set -a
source .env
set +a
```

**IntelliJ:** Run Configuration → Environment variables → `.env` 내용 붙여넣기 또는 EnvFile 플러그인 사용.

### 4. 애플리케이션 실행

```bash
./gradlew :finder-app:bootRun
```

기본 주소: **http://localhost:8080**

### 5. API 문서 (Swagger UI)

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

인증 없이 호출 가능한 경로는 `SecurityConfig` 기준입니다. 그 외는 **Access Token** (`Authorization: Bearer ...`) 이 필요합니다.

| 메서드 | 경로 | 인증 |
|--------|------|------|
| POST | `/api/v1/auth/email/send` | 불필요 |
| POST | `/api/v1/auth/join` | 불필요 |
| POST | `/api/v1/auth/login` | 불필요 |
| POST | `/api/v1/auth/reissue` | 불필요 |
| DELETE | `/api/v1/auth/withdraw` | 필요 |
| GET | `/api/v1/users/me` | 필요 |
| GET | `/api/v1/found-items?buildingName={건물명}` | 불필요 |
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
- 대상: `SEARCHING` 상태인 반대 타입만, 기본 **최대 5건**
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
- **파일 업로드:** `storage.provider: local` → 프로젝트 루트 `./uploads` (Git 제외)
- **이메일 미설정:** 서버는 기동될 수 있으나, **이메일 인증 발송 API** 호출 시 `MAIL_*` 설정이 필요합니다.
- **Redis:** 로그인·토큰 재발급·이메일 인증 코드에 사용됩니다. Docker Redis가 떠 있어야 합니다.

## CI/CD (GitHub Actions)

| 워크플로 | 트리거 | 실행 환경 |
|----------|--------|-----------|
| [ci.yml](.github/workflows/ci.yml) | PR, `develop`, `feat/**` | GitHub-hosted — 테스트·JAR 빌드 |
| [deploy.yml](.github/workflows/deploy.yml) | `main` push, 수동 | 빌드: GitHub-hosted → 배포: **Self-Hosted Runner (EC2)** |

배포는 **SSH 없이** Runner가 설치된 EC2에서 `docker pull` → `docker run` 합니다.

**Secrets:** `DOCKERHUB_USERNAME`, `DOCKERHUB_TOKEN`

**EC2 준비:** 레포를 `~/finders`에 clone, [`.env.example`](.env.example) → `~/finders/.env`, [`docker-compose.yaml`](docker-compose.yaml)로 DB/Redis. Docker Hub 이미지 `finders-server`, 컨테이너명 `finders-server`.

자세한 절차: [deploy/self-hosted-runner.md](deploy/self-hosted-runner.md)

## Git에 포함되지 않는 것

다음은 저장소에 없으며, 각 개발 환경에서 준비합니다.

- `.env` (비밀값)
- `postgres_data/` (Docker DB 볼륨)
- `uploads/` (로컬 업로드 파일)
- Gmail 앱 비밀번호, 운영용 JWT Secret

팀 내부 채널(슬랙, Notion 등)에서 `MAIL_*` 등을 공유받아 `.env`에 넣으세요.

## 문제 해결

**포트 충돌 (5432 / 6379 / 8080)**  
로컬에 이미 PostgreSQL·Redis·다른 앱이 떠 있으면 `docker-compose.yaml` 포트 매핑 또는 해당 프로세스를 조정하세요.

**DB 연결 실패**  
`docker compose ps` 로 컨테이너가 `running` 인지 확인하고, `application.yaml`의 JDBC URL이 `localhost:5432/finders_db` 인지 확인하세요.

**Redis 연결 실패**  
`finders-redis` 컨테이너 실행 여부를 확인하세요. 기본 호스트/포트는 `localhost:6379` 입니다.

## 라이선스 / 기여

팀 내부 규칙에 따릅니다.
