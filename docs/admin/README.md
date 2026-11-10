# 관리자 계정 및 관리자 API

이 기능은 `feat/admin`에서 추가했습니다. 기존 이메일/비밀번호 로그인으로 ADMIN 계정을 인증하고,
`/api/v1/admin/**`는 서버가 DB의 현재 ADMIN 권한을 확인해 허용합니다.
일반 회원가입으로는 USER만 생성되며 공개 관리자 가입/권한 승격 API는 제공하지 않습니다.

## 1. 최초 관리자 계정 생성

관리자는 서버 시작 시 **명시적으로 켠 경우에만** 한 번 생성합니다. 기본값은 비활성화입니다.
사용 중인 일반 회원 이메일과 다른 관리자 전용 이메일을 정하세요.

기존 `.env`에 아래 값을 추가합니다. `.env`가 이미 있다면 덮어쓰지 마세요.

```dotenv
ADMIN_BOOTSTRAP_ENABLED=true
ADMIN_BOOTSTRAP_EMAIL=admin@example.com
ADMIN_BOOTSTRAP_NAME=관리자
ADMIN_BOOTSTRAP_PASSWORD=
```

빈 비밀번호에 직접 정한 **12자 이상, UTF-8 기준 72바이트 이하** 비밀번호를 넣습니다.
정해진 기본 비밀번호는 없습니다. `.env`나 실제 비밀번호를 Git에 커밋하지 않습니다.
저장 시 BCrypt로 암호화합니다. 일반 회원과 이메일이 겹치면 서버 시작을 중단하며 자동 승격하지 않습니다.
이미 ADMIN 계정이 있으면 기존 비밀번호와 이름을 덮어쓰지 않습니다.

로컬에서 PostgreSQL/Redis가 실행 중인 상태로 JDK 21에서 다음을 실행하세요.
Docker 컨테이너가 이미 존재한다면 새로 만들지 말고 해당 컨테이너를 실행합니다.

```bash
cd /Users/jaewon/Downloads/finders-server-api
set -a
source .env
set +a
export SPRING_PROFILES_ACTIVE=local
./gradlew :finder-app:bootRun
```

로컬 기본 `ddl-auto: update`는 새 컬럼/관리자 작업 이력 테이블을 생성합니다.
계정 생성 후 `.env`의 `ADMIN_BOOTSTRAP_ENABLED`를 false로 변경하고 비밀번호 값을 지웁니다.
위와 같이 source한 터미널을 재사용하면 이미 export한 값도 갱신해야 합니다.

```bash
export ADMIN_BOOTSTRAP_ENABLED=false
unset ADMIN_BOOTSTRAP_PASSWORD
```

실행 중인 서버를 재시작할 때 false가 적용돼도 생성된 관리자 계정은 DB에 유지됩니다.
이 코드를 추가했다고 실제 개발/운영 DB에 관리자 계정을 자동 생성해 둔 것은 아닙니다.

## 2. 관리자 로그인과 접근 확인

Postman에서 일반 로그인과 같은 경로를 호출합니다.

```http
POST http://localhost:8080/api/v1/auth/login
Content-Type: application/json
```

```json
{"email":"admin@example.com","password":"직접 설정한 비밀번호"}
```

응답 data에는 기존 accessToken/refreshToken에 더해 `userId`, `role`, `admin`이 있습니다.
ADMIN이면 `role: "ADMIN"`, `admin: true`입니다.
기존 로그인 응답 필드명은 유지하므로 기존 클라이언트의 토큰 파싱도 유지됩니다.

이후 모든 관리자 API에 `Authorization: Bearer ACCESS_TOKEN`을 넣습니다.

```http
GET http://localhost:8080/api/v1/admin/me
GET http://localhost:8080/api/v1/admin/dashboard
```

대시보드 data 예시:

```json
{"pendingReportCount":3,"userCount":10,"lostPostCount":4,"foundPostCount":8}
```

`GET /api/v1/users/me`에도 `role`, `admin`, `suspended`가 추가되어 있습니다.
프론트에서는 `role == "ADMIN"`인 경우에만 관리자 메뉴를 표시하세요.
메뉴 노출 여부와 별개로 일반 회원/로그인하지 않은 사용자의 관리자 API 요청은 403으로 거절됩니다.
역할은 토큰의 클라이언트 값이 아니라 **DB의 현재 계정**에서 읽습니다. 기존 토큰으로도 권한 변경과 이용 제한을 확인합니다.

## 3. 신고 관리

```http
GET /api/v1/admin/reports?status=RECEIVED&page=0&size=20
GET /api/v1/admin/reports/1
PATCH /api/v1/admin/reports/1
```

목록 status는 RECEIVED(미처리), DISMISSED(반려), ACTION_TAKEN(조치 완료)이며 생략하면 전체를 조회합니다.
목록 응답은 `data: {"items":[...],"page":0,"size":20,"hasNext":false}` 형식입니다.
신고 목록/상세에는 다음이 포함됩니다.

- id, reporterId, reporterName, reportedUserId, reportedUserName
- postType, postId, postTitle (신고 당시 제목)
- reason (한국어 표시 문구), reasonCode (신고 enum), detail, createdAt
- status, isProcessed, processedAction (한국어), action (처리 enum)
- processedBy, processedAt, processingNote

탈퇴한 신고자/대상은 이름에 `탈퇴한 사용자`를 표시합니다. 신고 기록은 유지합니다.

PATCH 요청 예시:

```json
{"action":"DISMISS_REPORT","note":"검토 결과 위반 내용이 없어 반려합니다."}
```

| 프론트 버튼 | action | 실제 처리 |
| --- | --- | --- |
| 신고 반려 | DISMISS_REPORT | 신고를 DISMISSED로 처리 |
| 게시글 삭제 | DELETE_POST | 대상 게시물을 삭제하고 신고를 ACTION_TAKEN으로 처리 |
| 사용자 이용 제한 | SUSPEND_USER | 대상 회원을 제한하고 신고를 ACTION_TAKEN으로 처리 |

note는 선택이며 최대 1000자입니다. 처리자 ID는 로그인 계정에서 결정합니다.
같은 신고에 같은 action 재요청은 최초 결과를 반환하고 조치를 반복하지 않습니다.
처리 완료된 신고에 다른 action 요청은 409입니다. 신고 행 잠금으로 동시 처리를 직렬화합니다.
게시글이 이미 삭제된 경우에도 DELETE_POST로 신고를 처리 완료할 수 있습니다.
이용 제한하려는 대상이 이미 탈퇴했다면 404이며, 이 경우 다른 적절한 처리 동작을 선택하세요.

## 4. 사용자 관리

```http
GET /api/v1/admin/users?keyword=검색어&page=0&size=20
GET /api/v1/admin/users/2
PATCH /api/v1/admin/users/2/suspension
```

keyword는 이메일/이름 검색이며 생략하면 전체입니다. 응답에는 id/email/name/role/suspended,
suspensionReason/suspendedAt/createdAt이 있으며 비밀번호는 반환하지 않습니다.

제한 요청:

```json
{"suspended":true,"reason":"반복적인 허위 게시물 등록"}
```

해제 요청:

```json
{"suspended":false,"reason":"관리자 검토 후 해제"}
```

본인 또는 다른 ADMIN 계정은 이 API로 제한할 수 없습니다.
제한된 회원은 로그인/토큰 재발급/기존 토큰 API 사용 및 기존 WebSocket 송수신이 거절됩니다.
데이터는 삭제하지 않습니다. 제한 해제 후 기존 데이터와 계정을 다시 사용할 수 있습니다.
이미 발급된 토큰을 영구 폐기하는 기능은 아니므로 해제 후 유효기간이 남은 토큰은 다시 사용할 수 있습니다.

## 5. 게시글 관리

```http
GET /api/v1/admin/posts?postType=FOUND&page=0&size=20
GET /api/v1/admin/posts?postType=LOST&page=0&size=20
DELETE /api/v1/admin/posts/FOUND/1
```

종류를 필수로 구분하고 해결 완료 게시물도 포함합니다. 응답은 items/page/size/hasNext이며
각 게시물의 종류·ID·제목·본문·작성자 ID/이름·이미지·상태·등록 시각을 포함합니다.
삭제의 note 쿼리 파라미터는 선택(최대 1000자)입니다.
기존 게시물 서비스의 이미지/댓글/매칭 정리 로직을 재사용합니다. 채팅 및 신고 스냅샷은 보존합니다.

## 6. 작업 이력 및 프론트 연결

`GET /api/v1/admin/audit-logs?page=0&size=20`으로 관리자 조치 이력을 조회합니다.
신고 처리, 회원 제한/해제, 직접 게시글 삭제의 관리자 ID/대상/동작/설명/시각을 저장합니다.
신고 처리에서 이용 제한을 실행하면 회원 조치와 신고 처리 두 이력이 남습니다.
관리자 목록 API의 page는 0 이상, size는 1~100이며 기본값은 20입니다.

현재 확인한 Android 관리자 화면은 `sampleAdminReports`와 로컬 상태 변경을 사용합니다.
다음과 같이 실제 API로 교체해야 합니다.

| 화면/동작 | 연결할 API |
| --- | --- |
| 관리자 메뉴 표시 | 로그인 data.role 또는 GET /users/me의 data.role |
| 미처리 N건 | GET /admin/dashboard의 pendingReportCount |
| 신고 목록 | GET /admin/reports의 data.items |
| 신고 상세 | GET /admin/reports/{id} |
| 신고 상세 처리 확인 버튼 | PATCH /admin/reports/{id} |
| 사용자 관리 | GET /admin/users 및 PATCH suspension |
| 게시글 관리 | GET /admin/posts 및 DELETE posts |

`AdminReportUiModel.id`가 String이면 서버의 숫자 id를 toString()으로 매핑하세요.
reporterName/reportedUserName/postTitle/reason/createdAt/isProcessed/processedAction은 같은 이름으로 제공합니다.
createdAt/processedAt은 UTC ISO-8601이므로 기기 시간대로 변환합니다.
목록은 직접 배열이 아니라 data.items입니다. 사용자/게시글 관리 화면은 Android에서 추가 연결이 필요합니다.

## 7. 테스트와 운영 DB

```bash
./gradlew test :finder-app:bootJar --no-daemon --parallel
```

자동 테스트는 관리자 최초 생성/암호화/기존 계정 보호, 일반 회원·무인증 차단, 기존 토큰의 권한/제한 갱신,
신고 처리 상태·작업 기록·반복 처리, 이용 제한/해제, 기존 삭제 로직 호출을 검증합니다.
DB 테스트는 격리된 H2를 사용하며 개발/운영 DB를 수정하지 않습니다.

수동으로 ADMIN 로그인 → dashboard → 일반 USER 토큰으로 같은 API 403 → 신고 반려/삭제/제한 →
pendingReportCount 감소와 작업 이력 → 대상 로그인/기존 토큰 403 → 제한 해제 순서로 확인하세요.

`ddl-auto: update`에서는 재시작 시 새 컬럼/테이블을 생성합니다. validate/none 환경은
신고 테이블이 있는 상태에서 다음 SQL을 적용하고 새 코드를 시작합니다.

```bash
docker exec -i finders-db psql -v ON_ERROR_STOP=1 -U postgres -d finders_db < deploy/sql/20261102-admin.sql
```

기존 회원의 suspended는 false로 초기화되고 기존 신고의 처리 정보는 null로 유지됩니다.
운영 관리자 최초 생성은 운영 환경변수로 별도로 켜야 하며 로컬 계정을 생성해도 운영 계정이 생기지는 않습니다.
