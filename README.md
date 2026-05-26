# Finders Service

분실·습득물 플랫폼 **Finders** 백엔드 API입니다.  
Spring Boot 멀티 모듈 · 로컬 실행: **JDK 21**, **Docker**(PostgreSQL + Redis).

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

| 변수 | 비고 |
|------|------|
| `POSTGRES_USER`, `POSTGRES_PASSWORD` | 선택, docker-compose 기본값과 동일하면 생략 가능 |
| `JWT_SECRET` | 로컬 생략 가능, **운영·공유 환경에서는 필수 변경** |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | 이메일 인증 사용 시 (Gmail 앱 비밀번호) |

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
