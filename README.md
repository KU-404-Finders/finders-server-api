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
| GET | `/api/v1/found-items/**` | 불필요 |
| GET | `/api/v1/lost-items/**` | 불필요 |
| POST | `/api/v1/found-items`, `/api/v1/lost-items` | 필요 |

## 로컬 동작 참고

- **DB 스키마:** JPA `ddl-auto: update` 로 최초 실행 시 테이블이 생성됩니다. 운영 환경에서는 `validate` / `none` 등으로 변경해야 합니다.
- **파일 업로드:** `storage.provider: local` → 프로젝트 루트 `./uploads` (Git 제외)
- **이메일 미설정:** 서버는 기동될 수 있으나, **이메일 인증 발송 API** 호출 시 `MAIL_*` 설정이 필요합니다.
- **Redis:** 로그인·토큰 재발급·이메일 인증 코드에 사용됩니다. Docker Redis가 떠 있어야 합니다.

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
