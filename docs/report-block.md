# 게시글 신고 및 사용자 차단

## 신고 화면 연결

사진의 사유 선택 후 신고하기 버튼에서 `POST /api/v1/reports`를 호출합니다.
모든 신고/차단 API에는 `Authorization: Bearer ACCESS_TOKEN`이 필요합니다.
신고자 ID는 서버가 JWT에서 결정하며 클라이언트가 지정하지 않습니다.

```json
{
  "postType": "FOUND",
  "postId": 1,
  "reason": "SPAM_ADVERTISEMENT",
  "detail": null
}
```

- `postType`: FOUND(습득물), LOST(분실물). 같은 숫자 ID라도 종류가 다르면 별도 게시물입니다.
- `postId`: 실제 게시물 ID. 작성자 회원 ID가 아닙니다.
- `reason`: 아래 코드 중 하나. 필수입니다.
- `detail`: 추가 설명, 선택, 최대 1000자. 기타를 선택해도 설명은 필수가 아닙니다.

| 표시 문구 | reason 코드 |
| --- | --- |
| 스팸 또는 광고성 게시글 | SPAM_ADVERTISEMENT |
| 부적절한 내용 | INAPPROPRIATE_CONTENT |
| 허위 정보 | FALSE_INFORMATION |
| 분실물/습득물과 관련 없는 게시글 | UNRELATED_CONTENT |
| 기타 | OTHER |

`GET /api/v1/reports/reasons`도 같은 코드와 한국어 label 목록을 반환합니다.

성공 시 HTTP 200:

```json
{
  "success": true,
  "message": "신고가 정상적으로 접수되었습니다.",
  "data": {
    "id": 1,
    "postType": "FOUND",
    "postId": 1,
    "postTitle": "채팅 테스트용 검은 지갑",
    "reportedUserId": 2,
    "reason": "SPAM_ADVERTISEMENT",
    "reasonLabel": "스팸 또는 광고성 게시글",
    "detail": null,
    "status": "RECEIVED",
    "createdAt": "2026-10-27T08:00:00Z"
  }
}
```

같은 회원이 동일 게시물을 반복 신고하면 최초 신고를 반환합니다. 이유/접수 시각을 덮어쓰거나 건수를 늘리지 않습니다.
본인 게시물 신고/잘못된 입력은 400, 없는 게시물은 404입니다.
신고 대상 회원과 게시물 제목은 실제 게시물에서 읽어 보관하므로 클라이언트가 위조할 수 없습니다.
게시물이 삭제되어도 이미 접수한 신고 기록은 보존됩니다.
`GET /api/v1/reports/me?page=0`은 본인의 신고만 최신순, 페이지당 50개 반환합니다.
신고 접수만으로 게시물 삭제나 회원 제재를 자동 실행하지 않습니다.
관리자 조회/처리 API와 알림은 이번 구현 범위에 없습니다.

## 사용자 차단 화면 연결

게시물 상세 응답의 `userId`가 차단할 회원 ID입니다. 게시물 ID를 사용하지 마세요.

| 요청 | 동작 |
| --- | --- |
| POST /api/v1/users/2/block | 로그인한 사용자가 2번 회원 차단. Body 없음 |
| DELETE /api/v1/users/2/block | 로그인한 사용자가 설정한 2번 회원 차단 해제. Body 없음 |
| GET /api/v1/users/me/blocks?page=0 | 본인의 차단 목록, 최신순, 페이지당 50개 |

차단 성공 data: `{"blockedUserId":2,"createdAt":"2026-10-27T08:00:00Z","blockedUserName":"채팅테스트B"}`.
`GET /api/v1/users/me/blocks`의 각 항목에도 `blockedUserName`이 포함됩니다.
이름은 서버의 현재 사용자 정보에서 일괄 조회하므로 iOS/Android 모두 이 값을 표시하세요.
대상 사용자가 없는 이전 차단 기록은 `탈퇴한 사용자`로 표시합니다. DB 스키마 변경은 필요 없습니다.
중복 차단/이미 해제된 차단의 해제는 성공합니다. 자기 자신/존재하지 않는 회원의 차단은 400입니다.
차단 해제는 상대가 나를 차단한 기록에는 영향을 주지 않습니다.

### 실제 제한 범위

- 어느 한쪽이라도 차단하면 두 회원 간 새 채팅방 생성, 메시지 전송, 새 방 토픽 구독이 403/접근 거절됩니다.
- 이미 연결된 WebSocket도 방 메시지·읽음 이벤트 전달 전에 차단 여부를 재확인합니다.
  연결 자체를 닫지는 않으며 차단 후 SEND/SUBSCRIBE 시 STOMP ERROR로 끊길 수 있습니다.
- 두 사람의 방은 목록에서 제외되지만 기존 방/대화/읽음 기록을 삭제하지 않습니다.
  참여자의 기존 이력 조회는 허용합니다. 양쪽 차단이 모두 해제되면 기존 방을 재사용할 수 있습니다.
- 차단자의 인증된 GET `/api/v1/found-items`, 건물별 목록, `/api/v1/lost-items`에서 대상 작성자의 게시물을 제외합니다.
- 차단자의 인증된 분실물/습득물 상세 조회는 해당 작성자 게시물을 404로 처리합니다.
- 로그아웃한 공개 조회에는 개인 차단 목록을 적용할 수 없으므로 공개 게시물은 계속 보입니다.
- 댓글·매칭 결과·이미지 URL 접근까지 일괄 차단하는 기능은 이번 범위에 없습니다.

## Android 연결 시 유의 사항

확인한 Android `PostDetailScreen.kt`의 신고·차단 콜백은 현재 println과 완료 화면만 실행합니다.
해당 콜백에서 API를 호출하고 성공 응답을 받은 뒤에만 완료 화면을 표시해야 합니다.
화면에 표시한 한국어 신고 사유는 위 enum 코드로 매핑해 보내세요.

현재 `RetrofitClient.kt`는 공개 분실물/습득물 GET에서 JWT를 생략합니다.
**차단에 따른 게시물 숨김을 사용하려면 로그인된 GET에도 Authorization을 첨부해야 합니다.**
GET의 공개 접근은 유지되므로 토큰 없는 조회도 가능하지만 개인 필터는 적용되지 않습니다.
차단 성공 후 목록을 재조회하고 해당 사용자와 열려 있는 채팅 화면을 종료하세요.
차단 목록/채팅 목록 변경은 앱 복귀·재연결 때도 다시 조회하세요.

## 로컬 테스트

JDK 21에서:

```bash
./gradlew test :finder-app:bootJar --no-daemon --parallel
./gradlew :finder-app:bootRun
```

1. B로 습득물/분실물 게시물 등록. 실제 id와 B의 userId를 확인합니다.
2. A 토큰으로 신고 POST. GET /reports/me에서 저장 확인. 같은 요청을 재전송해 id가 같은지 확인합니다.
3. B 토큰으로 본인 게시물 신고 시 400, 다른 회원 토큰으로는 자기 신고 내역만 나오는지 확인합니다.
4. A/B 채팅방에서 메시지를 보낸 후 A 토큰으로 B 차단 POST.
5. A 토큰으로 게시물 목록/상세 조회 시 대상 게시물 제외/404를 확인합니다. 토큰 없이 조회 시 공개 결과는 유지됩니다.
6. A/B 모두 새 채팅방 생성과 기존 방 SEND가 거절되는지 확인합니다. 방 목록은 양쪽에서 제외되며 이력은 보존됩니다.
7. A가 차단 해제 후 같은 방에서 메시지를 보낼 수 있는지 확인합니다.

## DB 적용

로컬 `ddl-auto: update`는 재시작 시 새 post_reports/user_blocks 테이블을 생성합니다.
운영 `validate/none` 환경에서는 새 코드 배포 전에 다음 PostgreSQL SQL을 적용하세요.

```bash
docker exec -i finders-db psql -v ON_ERROR_STOP=1 -U postgres -d finders_db < deploy/sql/20261027-reports-blocks.sql
```

기존 게시물·채팅 데이터는 삭제하지 않습니다. PostgreSQL 실행 DB에 이 SQL을 자동 적용하지는 않습니다.
