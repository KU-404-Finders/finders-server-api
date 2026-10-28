# 비밀번호 재설정 구현 보고 및 검증 안내

확인일: 2026-10-28. 작업 브랜치: `feat/reset-password`. 로컬 구현/자동 테스트 결과이며 운영 배포 증거는 아니다.

## 간략 보고

- 사용자가 작성한 DTO 4개, `User.changePassword()`, SecureRandom·메일·Redis 보조 메서드를 이어받았다.
- 이메일 인증번호 요청 → 코드 검증/일회용 resetToken 발급 → 비밀번호 확정의 서버 기능을 완성했다.
- 가입 여부를 드러내지 않는 접수 응답, 비동기 메일, 발송/검증 제한, 코드·토큰 만료/일회용 처리를 추가했다.
- 비밀번호 변경 시 BCrypt 저장, 기존 Refresh Token 삭제, DB 커밋 후 변경 알림 메일을 구현했다.
- 신규 자동 테스트 33개 통과(건너뜀 0), 전체 `test`, `:finder-app:bootJar`, `git diff --check` 통과.
- Android 코드는 수정하지 않았다. 전달 명세는 [Android 작업 요청](android-password-reset.md)에 있다.
- 운영 배포·실제 SMTP 수신 검증은 수행하지 않았다.

## 구체 보고

### 기존 작업에서 이어받은 부분

시작 시 핵심 서비스는 빈 클래스였으며 컨트롤러/공개 경로/테스트는 없었다. 기존 작업의 DTO 필드명과 엔티티 변경 메서드는 유지했다. 비밀번호 재설정 입력에는 BCrypt 입력 한도에 맞춘 72자 상한과 토큰/이메일 길이 검증, Swagger 설명을 보강했다. 회원가입의 기존 정책 자체는 변경하지 않았다.

### 모듈별 변경

| 모듈 | 주요 파일 | 역할 |
|---|---|---|
| finder-common | `PasswordReset*Request`, `PasswordResetVerifyResponse` | 입력 검증, 응답, Swagger 필드 설명, 인증값 toString 마스킹 |
| finder-common | `PasswordResetRateLimitException`, `PasswordResetUnavailableException` | 안전한 오류 메시지와 재시도 시간 |
| finder-domain | `PasswordResetService`, `PasswordResetRequested`, `PasswordResetCompleted` | 요청/검증/변경 처리와 이메일 이벤트 |
| finder-domain | 기존 `User.changePassword()` | 엔티티의 비밀번호 해시 변경 |
| finder-external | `PasswordResetStore`, `PasswordResetSecrets` | 독립 Redis 상태, 안전한 난수, 지문, 원자적 상태 전이 |
| finder-external | `EmailService`, `RedisService` | 인증/완료 메일, SecureRandom, Refresh Token 조건부 교체 |
| finder-app | `PasswordResetController`, `PasswordResetExceptionHandler` | 공개 JSON API, 400/429/503/500, 입력값 노출 방지 |
| finder-app | `PasswordResetMailListener`, `AsyncConfig` | 매칭과 분리된 메일 실행기, DB 커밋 후 알림 |
| finder-app | `SecurityConfig`, `ApiResponsePasswordResetVerifyDoc` | 정확히 3개 POST만 공개, 응답 스키마 문서화 |
| finder-app | `AuthService.reissue()` | 삭제된 Refresh Token을 동시 재발급이 되살리는 경합 방지 |
| finder-app | `application.yaml` | SMTP 연결 5초/읽기·쓰기 10초 타임아웃 |

### 동작과 판단

1. request는 가입 여부를 조회하지 않고 이메일/IP 제한 검사와 상태 예약 후 이벤트를 발행한다. 등록/미등록 모두 동일한 응답이며 SMTP 처리 시간을 기다리지 않는다.
2. 백그라운드 작업이 등록 계정을 확인하고 6자리 코드를 생성한다. Redis에는 코드의 BCrypt 해시를 저장한다. 이미 새로운 요청으로 교체된 오래된 작업은 상태를 덮어쓰거나 삭제하지 못한다.
3. verify는 입력 코드를 BCrypt로 비교하고 Lua에서 현재 코드 일치·시도 횟수·코드 폐기·토큰 저장을 함께 처리한다. Redis 검증과 코드 소비를 분리했을 때 생기는 동시 성공/새 코드 삭제 문제를 막는다.
4. resetToken은 이메일 지문(selector)과 256비트 난수로 구성한다. 앱은 구조를 해석하지 않는다. Redis에는 토큰 원문 대신 전체 토큰의 SHA-256 지문을 저장한다.
5. confirm은 토큰 지문 확인과 소비를 Redis에서 한 번에 처리하고, JPA 트랜잭션으로 새 BCrypt 해시를 저장한다. 기존 `RT:{email}`을 삭제한다.
6. 새 request는 이전 코드/토큰 상태를 교체한다. 인증 실패 5회 뒤에는 코드가 폐기되며 성공한 코드/토큰은 다시 사용할 수 없다. 회원가입 인증 Redis 키와 공유하지 않는다.
7. 변경 완료 메일은 `AFTER_COMMIT` 이벤트에서만 보내므로 DB 롤백 시 발송하지 않는다. 알림 발송 실패는 이미 완료된 비밀번호 변경을 실패 응답으로 바꾸지 않고 개인정보 없는 오류 로그로 남긴다.
8. 재발급 시 `GET → SET` 대신 `현재 Refresh Token과 일치할 때만 교체`하는 Lua를 사용한다. 비밀번호 재설정이 먼저 삭제한 Refresh Token을 오래 걸린 재발급 요청이 복원하지 못한다.

| 상태/제한 | 값 |
|---|---|
| 인증번호 | 숫자 6자리, 5분 TTL, 최대 5회 검사 |
| resetToken | 10분 TTL, 1회 사용 |
| 발송 재요청 | 이메일당 최소 60초 간격 |
| 발송량 | 이메일당 시간당 5회, IP당 시간당 20회 |
| 검증량 | 이메일당 10분 10회, IP당 10분 60회 |
| 비밀번호 확정 | IP당 10분 30회 |
| 새 비밀번호 | 영문 ASCII/숫자만, 각각 1자 이상, 6~72자 |
| 메일 실행기 | 스레드 2개, 대기열 100개, 포화 시 접수 503 |

요청 제한은 Redis에서 카운터와 TTL을 원자적으로 설정한다. 제한 초과 시 429와 `Retry-After`(초)를 반환한다. 60초 내 재요청은 이메일 시간당 접수량을 차감하지 않지만 IP 제한에는 포함된다. 거절된 요청도 앞서 통과한 제한 항목에는 집계될 수 있다. 신규 API의 응답에는 `Cache-Control: no-store`를 설정한다.

### 테스트 결과

```bash
./gradlew compileJava --offline
./gradlew :finder-domain:test --tests '*PasswordReset*' :finder-app:test --tests '*PasswordReset*' :finder-external:test --tests '*PasswordReset*' --offline
./gradlew test :finder-app:bootJar --offline
git diff --check
```

모두 통과했다. 기존 경고(deprecated API, Mockito 동적 agent)는 남아 있다.

최신 main 반영 후 전체 테스트 집계는 220개 중 208개 통과/12개 건너뜀/실패 0개다. 건너뛴 기존 테스트는 전용 PostgreSQL URL이 필요한 임베딩 테스트 10개와 외부 참조 이미지 경로가 필요한 스토리지 테스트 2개다. 이번 비밀번호 재설정 테스트는 33개 모두 실행했다.

| 테스트 | 개수 | 확인 내용 |
|---|---:|---|
| PasswordResetServiceTest | 12 | 등록/미등록 흐름, 코드 해시, 토큰 지문, 메일 실패 정리, 비밀번호/Refresh 처리 |
| PasswordResetPersistenceTest | 2 | H2/JPA 실트랜잭션의 커밋/롤백과 커밋 후 이벤트 |
| PasswordResetStoreIntegrationTest | 7 | 실제 독립 Redis, 8개 동시 요청의 단일 성공, 5회 실패, 만료, 재요청, 오래된 작업, 요청 제한, Refresh 삭제 경합 |
| PasswordResetApiTest | 7 | 실제 Security 필터/MVC를 통한 JWT 없는 접근, JSON 계약, 입력 검증, 오류/Retry-After, 기존 보호 경로 |
| PasswordResetMailListenerTest | 2 | 비동기 처리, 대기열 포화, 완료 알림 실패 격리 |
| AuthServicePasswordResetTest | 3 | 새/이전 비밀번호 로그인, 삭제된 Refresh 재발급 거부, 정상 재발급/Access 토큰 거부 |

Redis 통합 테스트는 임의의 빈 포트에서 데이터 저장을 끈 테스트 전용 `redis-server`를 기동하고 종료한다. 개발/운영 Redis를 접속하거나 flush하지 않는다. 로컬에 `redis-server`가 없으면 이 테스트는 건너뛰므로 CI에서도 실행하려면 바이너리를 설치하거나 `PASSWORD_RESET_REDIS_SERVER`로 경로를 지정해야 한다. 이번 실행에서는 7개 모두 실행되었다.

### 남은 검증 경계와 운영 판단

- 실제 SMTP 수신/스팸함, 운영 PostgreSQL, Android 실기기, 운영 배포는 아직 확인하지 않았다. H2 검증은 운영 PostgreSQL 검증을 대체하지 않는다.
- 현 Android Base URL은 HTTP다. 서버 담당자가 확인한 HTTPS 주소로 바꾸는 작업을 Android 전달 목록에 포함했다. 운영 인증정보를 평문 HTTP로 전송해서는 안 된다.
- `RT:{email}` 삭제는 Refresh 재발급을 차단한다. 이미 발급된 Access Token은 현재 설정상 최대 1시간 유효하며, 기존 WebSocket 세션을 강제로 종료하지 않는다. 즉시 전체 세션 차단은 별도 credential version/차단 목록 설계가 필요하다.
- DB와 Redis는 하나의 분산 트랜잭션이 아니다. 토큰을 먼저 소비한 뒤 장애/DB 롤백이 발생하면 토큰은 복구하지 않고 새 인증을 요구한다. 비밀번호는 롤백되더라도 기존 Refresh가 먼저 폐기될 수 있다.
- 메일 대기열은 메모리 기반이다. 프로세스 종료/SMTP 오류로 발송이 실패할 수 있으며 자동 재시도나 영속 outbox는 없다. 접수 200은 메일 수신 보장이 아니다. 완료 알림 실패는 서버 로그를 확인한다.
- IP는 `HttpServletRequest.getRemoteAddr()`를 사용한다. 애플리케이션에서 임의 `X-Forwarded-For`를 신뢰하지 않는다. 프록시 환경에서는 여러 사용자가 같은 IP로 집계될 수 있으므로 신뢰 프록시에서 실제 IP를 안전하게 전달하는 설정과 제한량을 배포 전에 확인한다.
- 이메일 정규화 정책은 기존 가입/로그인과 맞춰 임의 변경하지 않았다. 저장된 이메일과 동일한 주소를 사용한다.
- DB 스키마/의존성 업그레이드는 없다. 기존 미커밋 작업과 Git index 상태를 임의 초기화하지 않았고 Android 작업 트리는 수정하지 않았다.

### 배포 후 실제 계정으로 확인할 순서

1. 가입된 건국대 이메일로 request를 보내고 접수 응답과 메일 수신을 확인한다. 인증값을 로그·문서에 복사하지 않는다.
2. 수신 코드로 verify 후 resetToken을 confirm에 전달한다.
3. 새 비밀번호 로그인 성공, 이전 비밀번호 실패를 확인한다.
4. 변경 전 보유한 Refresh Token의 `/auth/reissue` 실패와 변경 알림 메일 수신을 확인한다.
5. 같은 코드/토큰 재사용 거부와 60초 재발송 제한/429를 확인한다.
6. Android 완료 기준은 [전달 문서](android-password-reset.md)에 따라 함께 확인한다.

보안 설계 참고: [OWASP 비밀번호 재설정 지침](https://cheatsheetseries.owasp.org/cheatsheets/Forgot_Password_Cheat_Sheet.html), [Spring Data Redis 원자적 스크립트 실행](https://docs.spring.io/spring-data/redis/reference/redis/scripting.html).
