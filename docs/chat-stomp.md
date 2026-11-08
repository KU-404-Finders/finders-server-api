# STOMP 실시간 채팅

기존 회원 간 1:1 텍스트 채팅. 방 참여자는 생성자와 recipientId 두 명으로 고정됩니다.
동일한 게시물(`postType` + `postId`)과 동일한 두 회원의 생성 요청은 기존 방을 재사용합니다(A→B/B→A 동일).
같은 상대라도 게시물이 다르면 별도 방입니다. 분실물/습득물 ID가 같아도 종류가 다르면 별도 방입니다.
메시지별 미확인 인원 수(1 또는 0)와 참여자별 누적 읽음 위치를 지원합니다.
개인별 방 숨김/재입장을 지원합니다. 그룹 채팅, 첨부파일, 영구 삭제, 분실물 게시글 연결은 이번 범위에 없습니다.

## REST (Authorization: Bearer ACCESS_TOKEN 필요)

- POST /api/v1/chat/rooms — {"recipientId": 2, "postType": "FOUND", "postId": 10}
  - recipientId는 필수인 상대 회원 ID이고 postId는 게시물 ID입니다.
  - 게시물별 채팅은 postType/postId를 함께 보냅니다. 둘 중 하나만 보내면 400입니다.
  - 구버전 Android의 {"recipientId": 2} 요청도 지원합니다. 이 요청은 게시물 없는 일반 방을 재사용하며 게시물별 구분은 할 수 없습니다.
  - postType: FOUND=습득물, LOST=분실물. 실제 존재하는 게시물이며 작성자가 두 참여자 중 한 명이어야 합니다.
  - 다른 참여자의 ID와 같은 게시물 정보로 요청하면 같은 방을 반환합니다. 자신과의 채팅은 불가합니다.
- GET /api/v1/chat/rooms?page=0 — 본인 방, 페이지당 50개, 최신 활동(마지막 메시지/빈 방 생성) 내림차순
- GET /api/v1/chat/rooms/{id}/messages?size=50&beforeId=100 — 최신순, size 1~100
  최초 요청은 beforeId 생략. 다음 요청은 직전 결과의 가장 작은 id 사용.
  없는 방/다른 사람의 방은 접근 금지입니다.
- 공통 응답은 기존 ApiResponse 형식입니다.

현재 Android 소스와 맞춘 호환 범위/변경 지점은 [Android 채팅 연동 확인](android-chat-compatibility.md)을 참고하세요.

### 게시물별 방 목록과 Android 연동

생성 응답의 data는 방 객체이며, 목록 응답의 data는 기존과 동일하게 방 객체 배열입니다.
방 객체 예시(숫자와 시각은 예시):

```json
{
  "id": 2,
  "creatorId": 1,
  "recipientId": 2,
  "createdAt": "2026-10-24T08:00:00Z",
  "postType": "FOUND",
  "postId": 10,
  "postTitle": "도서관에서 지갑을 주웠습니다",
  "roomName": "도서관에서 지갑을 주웠습니다",
  "lastMessageId": 7,
  "lastMessage": "지갑 색상이 어떻게 되나요?",
  "lastMessageAt": "2026-10-24T08:10:00Z",
  "lastMessageSenderId": 1
}
```

- 목록 제목에는 `roomName`, 대화 미리보기에는 `lastMessage`, 시각에는 `lastMessageAt`을 사용하세요.
- `createdAt`은 방 생성 시각이고 `lastMessageAt`은 마지막 메시지 전송 시각입니다.
  메시지가 없는 방의 lastMessageId/lastMessage/lastMessageAt/lastMessageSenderId는 null입니다.
- 날짜는 UTC ISO-8601(`Z`)입니다. Android에서 기기 시간대로 변환해 표시하세요.
- 게시물 상세에서 채팅 시작 시 그 게시물의 종류/ID와 작성자 회원 ID(recipientId)를 보냅니다.
- `postTitle`과 `roomName`은 조회 시 현재 게시물 제목입니다. 삭제된 게시물은 생성 당시 제목을 유지하며,
  이력은 계속 조회할 수 있습니다. 삭제된 게시물로 새 방 생성/생성 API 재입장은 거부됩니다.
- `/user/queue/chat-rooms`의 ROOM_LIST_CHANGED를 받으면 목록을 재조회해 마지막 메시지·시각·순서를 갱신하세요.
- 읽음/안읽음은 기존대로 메시지의 `unreadCount`와 읽음 토픽을 사용합니다.

메시지 REST 이력 및 STOMP 수신에도 `postType`, `postId`를 포함합니다.
`createdAt`은 해당 메시지 전송 시각이며 클라이언트가 보내지 않아도 서버가 기록합니다.

## WebSocket

네이티브 WebSocket /ws/chat (SockJS 미사용).
STOMP CONNECT 헤더 Authorization에 기존 로그인 API의 ACCESS JWT를 넣습니다.
HTTP Upgrade는 공개지만 CONNECT/SEND/SUBSCRIBE는 서버에서 검증합니다.
URL 쿼리 파라미터로 JWT를 전달하지 마세요.

- 연결: ws://localhost:8080/ws/chat (HTTPS 서비스는 wss://도메인/ws/chat)
- 구독: /topic/chat/rooms/{roomId}
- 발행: /app/chat/rooms/{roomId}/messages
- 본문: {"content":"안녕하세요"}
- 수신: {"id":1,"roomId":1,"senderId":1,"content":"안녕하세요","createdAt":"...","unreadCount":1,"postType":"FOUND","postId":10}
- 메시지 처리 오류: /user/queue/chat-errors 구독 (ApiResponse 실패 응답)
- CONNECT/구독 권한 오류는 STOMP ERROR 및 연결 종료로 처리됩니다.
- 발신자 ID/시간은 서버에서 결정합니다. 클라이언트가 지정하지 않습니다.

@stomp/stompjs 예시 (accessToken과 roomId는 로그인/방 생성 응답에서 가져오기):

```javascript
import { Client } from '@stomp/stompjs';

const client = new Client({
  brokerURL: 'ws://localhost:8080/ws/chat',
  reconnectDelay: 5000,
  heartbeatIncoming: 0,
  heartbeatOutgoing: 10000,
  // 재연결 전 최신 토큰을 설정하세요. 만료 시 REST 재발급 후 다시 연결합니다.
  beforeConnect: async () => {
    client.connectHeaders = { Authorization: 'Bearer ' + accessToken };
  },
  onConnect: () => {
    client.subscribe('/topic/chat/rooms/' + roomId, frame => {
      const message = JSON.parse(frame.body);
      console.log(message); // 화면 렌더링은 textContent 사용, HTML로 삽입하지 않기
    });
    client.subscribe('/user/queue/chat-errors', frame => console.error(JSON.parse(frame.body)));
  },
  onStompError: frame => console.error(frame.headers.message),
});
client.activate();
// 연결 완료 후 전송:
// client.publish({destination: '/app/chat/rooms/' + roomId + '/messages',
//   body: JSON.stringify({content: '안녕하세요'}), headers: {'content-type': 'application/json'}});
// 화면 종료 시 client.deactivate();
```

재접속 시 먼저 구독한 후 REST 내역을 조회하고 메시지 id로 중복을 제거하세요.
전송 후 자동 재시도는 중복 저장을 만들 수 있습니다(이번 구현에는 idempotency key 없음).
토큰 만료 후 송신/새 구독은 거부되고 기존 구독으로의 수신도 중단됩니다.
유휴 상태에서는 만료 알림이 따로 오지 않으므로 프론트에서 만료 전에 갱신 후 재접속하세요.

## 읽음 처리: 메시지 옆의 1 없애기

### 원리와 API

채팅방에 creatorLastReadMessageId / recipientLastReadMessageId를 저장합니다.
null은 아직 읽음 요청을 보내지 않았다는 뜻입니다. 상대의 읽음 ID가 메시지 ID 이상이면
그 메시지의 unreadCount는 0, 아니면 1입니다. 발신자 본인은 미확인 인원에 포함하지 않습니다.
이 값은 방 목록의 미확인 메시지 개수가 아니라 **각 메시지를 아직 읽지 않은 상대 인원 수**입니다.

- PATCH /api/v1/chat/rooms/{roomId}/read — {"lastReadMessageId": 42}
  - Authorization: Bearer ACCESS_TOKEN 필수. readerId는 토큰에서 결정합니다.
  - 성공 data: {"roomId":1,"readerId":2,"lastReadMessageId":42}
- GET /api/v1/chat/rooms/{roomId}/read — 재접속 시 양쪽의 읽음 위치 조회
  - data: {"roomId":1,"creatorId":1,"recipientId":2,"creatorLastReadMessageId":null,"recipientLastReadMessageId":42}
- STOMP 발행: /app/chat/rooms/{roomId}/read — PATCH와 같은 본문
- STOMP 구독: /topic/chat/rooms/{roomId}/read — 양쪽 참여자에게 ReadReceipt 전송
  - 이벤트 본문: {"roomId":1,"readerId":2,"lastReadMessageId":42}
  - REST와 STOMP 어느 방식으로 읽어도 같은 이벤트가 발생합니다. 기존 메시지 토픽과 분리됩니다.
- GET /api/v1/chat/rooms/{roomId}/messages — 모든 메시지에 unreadCount 필드 추가

중복/과거 ID 요청은 성공하지만 읽음 위치는 감소하지 않습니다(응답도 실제 저장된 최대 ID).
0·음수·없는 ID·다른 방의 메시지 ID는 400, 방 비참여자의 REST 요청은 403입니다.
STOMP의 권한 오류는 연결 ERROR, 유효하지 않은 본문은 /user/queue/chat-errors로 처리합니다.
읽음 요청은 해당 ID **이하의 방 메시지를 모두 읽음**으로 봅니다. 일부만 읽은 상태에서
화면에 보이지 않은 최신 ID를 보내면 안 됩니다. 조회·구독·전송만으로 읽음 처리하지 않습니다.

### 프론트 연동 (이 저장소에는 화면 코드가 없음)

1. 메시지 토픽과 읽음 토픽을 모두 구독합니다.
2. 내역과 GET /read 상태를 조회합니다. 재접속/탭 복귀 시에도 다시 조회합니다.
3. 방 화면이 활성화되고 메시지가 실제 표시된 후, 표시한 마지막 메시지 ID로 PATCH 또는 STOMP 읽음을 보냅니다.
4. ReadReceipt를 받으면 해당 readerId의 읽음 위치를 Math.max로 갱신합니다.
5. 내 메시지는 unreadCount가 1일 때만 `1`을 표시하고, 0이면 표시를 숨깁니다.

읽음 이벤트가 메시지보다 먼저 도착하거나 오래된 내역 응답이 나중에 도착할 수 있습니다.
읽음 위치를 캐시하고 새로 들어온 메시지에도 적용해야 `1`이 다시 생기지 않습니다.
다음은 상태 처리 예시입니다(실제 UI 상태 변경/렌더링과 연결 필요):

```javascript
const cursors = new Map(); // 방마다 별도 보관
const messagesById = new Map();

function mergeCursor(readerId, messageId) {
  cursors.set(readerId, Math.max(cursors.get(readerId) ?? 0, messageId ?? 0));
  for (const message of messagesById.values()) {
    if (message.senderId !== readerId && message.id <= cursors.get(readerId)) {
      message.unreadCount = 0;
    }
  }
  // 여기서 UI 상태 갱신/재렌더링
}

function mergeMessage(message) {
  const previous = messagesById.get(message.id);
  const readByOther = [...cursors].some(([readerId, id]) =>
    readerId !== message.senderId && id >= message.id);
  message.unreadCount = readByOther || previous?.unreadCount === 0 ? 0 : message.unreadCount;
  messagesById.set(message.id, message);
  // 내 메시지 && unreadCount === 1이면 1 표시, 그 외 숨기기
}

// onConnect 안에서 메시지 구독 외에 추가:
client.subscribe(`/topic/chat/rooms/${roomId}/read`, frame => {
  const receipt = JSON.parse(frame.body);
  mergeCursor(receipt.readerId, receipt.lastReadMessageId);
});
// GET /read의 data를 받은 뒤 mergeCursor를 creator/recipient 각각 호출하세요.
// 메시지 수신과 REST 내역은 모두 mergeMessage에 전달하세요.

// 화면에서 실제 확인했을 때만 호출 (단순 수신 콜백에서 자동 호출하지 않기):
function markVisibleMessagesRead(lastVisibleMessageId) {
  if (!client.connected || document.visibilityState !== 'visible') return;
  client.publish({
    destination: `/app/chat/rooms/${roomId}/read`,
    headers: {'content-type': 'application/json'},
    body: JSON.stringify({lastReadMessageId: lastVisibleMessageId}),
  });
}
```

단순 브로커 이벤트에는 재전송 보장이 없습니다. 재접속 시 REST 조회로 복구하세요.
읽음 알림을 못 받았더라도 저장된 읽음 상태가 진실의 원천입니다.

### Postman 검증

1. A가 메시지를 보내고 실제 메시지 ID(N)를 확인합니다. 최초 unreadCount는 1입니다.
2. A는 /topic/chat/rooms/1/read도 별도 subscription ID로 구독합니다.
3. B의 Bearer Token으로 PATCH http://localhost:8080/api/v1/chat/rooms/1/read 를 호출합니다.
   JSON 본문은 {"lastReadMessageId":N}입니다(N을 실제 숫자로 변경).
4. A·B의 읽음 토픽에 readerId=B의 ID인 이벤트가 오는지 확인합니다.
5. GET /api/v1/chat/rooms/1/messages에서 해당 메시지 unreadCount가 0인지 확인합니다.
6. 새 메시지는 다시 1, 이전 읽음 요청 재전송 후에도 읽음 위치가 감소하지 않는지 확인합니다.
7. 서버 재시작 후에도 GET /read와 내역 상태가 유지되는지 확인합니다.

## 설정 / 배포

### 기존 DB의 게시물별 채팅 전환 (필수)

기존 `uk_chat_room_pair` 제약은 같은 두 사람이 다른 게시물에서도 방을 만드는 것을 막습니다.
`ddl-auto: update`만으로는 이 옛 제약이 제거되지 않으므로 **기존 백엔드 종료 → 아래 SQL 실행 → 새 백엔드 시작** 순서로 배포합니다.
기존 데이터가 있는 DB는 먼저 백업하세요. 저장소 루트에서 개발용 기본 Docker DB에 적용하는 명령:

```bash
docker exec -i finders-db psql -v ON_ERROR_STOP=1 -U postgres -d finders_db < deploy/sql/20261024-post-chat.sql
./gradlew :finder-app:bootRun
```

운영은 해당 운영 DB 접속 정보로 같은 SQL을 적용하세요. 이 파일은 PostgreSQL용이며 코드 변경만으로 자동 실행되지 않습니다.
새 DB에 chat_rooms/chat_messages가 아직 없다면 새 코드의 `ddl-auto: update`로 처음 생성하면 됩니다.
SQL은 게시물/마지막 메시지 열과 새 고유 제약/정렬 인덱스를 추가하고 기존 방의 마지막 메시지를 채웁니다.
대화나 읽음 커서는 삭제/변경하지 않습니다. 다시 실행해도 데이터 삭제 없이 적용됩니다.

이전 방에는 게시물 정보가 없으므로 postType/postId/postTitle은 null, roomName은 `이전 채팅`입니다.
작성 게시물을 추측해 연결하지 않으며 기존 방과 메시지를 보존합니다. 새 게시물별 방은 별도로 생성됩니다.
기존 방에 게시물을 연결하려면 별도 데이터 매핑이 필요합니다.

CHAT_ALLOWED_ORIGINS=http://localhost:3000,http://localhost:5173
실제 웹 Origin(스킴+호스트+포트)을 쉼표로 설정하세요. 기본은 위 개발 Origin만 허용합니다.
이 설정은 WebSocket Origin 검사이며 REST의 CORS 설정을 대신하지 않습니다.
기존 docker-compose.home.yml은 finders-server의 env_file로 .env를 읽으므로
배포 서버 .env에 CHAT_ALLOWED_ORIGINS를 넣고 앱 컨테이너를 재생성하세요.
기존 Traefik 프록시는 WebSocket Upgrade를 지원하므로 별도 Nginx 설치는 필요 없습니다.

새 JPA 테이블 chat_rooms, chat_messages는 현재 프로젝트 ddl-auto:update 설정으로 생성됩니다.
운영에서 validate를 쓰는 경우 별도 스키마 마이그레이션 후 배포해야 합니다.
읽음 기능은 chat_rooms에 nullable BIGINT 컬럼 두 개를 추가합니다.
현재 ddl-auto:update에서는 재시작 시 생성됩니다. 수동 적용 환경의 PostgreSQL SQL:
```sql
ALTER TABLE chat_rooms ADD COLUMN IF NOT EXISTS creator_last_read_message_id BIGINT;
ALTER TABLE chat_rooms ADD COLUMN IF NOT EXISTS recipient_last_read_message_id BIGINT;
```
기존 기록은 읽음 여부를 알 수 없으므로 초기에는 미확인(1)이며, 실제 읽음 요청 이후 갱신됩니다.
송신/읽음 갱신은 방 행 잠금으로 직렬화하여 동시 요청의 진행 상태 유실과 늦은 메시지 커밋을 방지합니다.
방의 회원 ID는 FK가 아닌 스칼라 ID이며 회원 탈퇴 시 메시지는 보존됩니다.
회원 탈퇴 커밋 후 해당 계정의 기존 채팅 세션은 모두 무효화됩니다.
일반 로그아웃 시 토큰 즉시 폐기는 별도 기능입니다.

별도로 Nginx를 사용하는 배포 환경에서만 서버 블록에 다음 location을 추가하세요:
```nginx
location /ws/chat {
    proxy_pass http://127.0.0.1:8080;
    proxy_http_version 1.1;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "upgrade";
    proxy_set_header Host $host;
    proxy_read_timeout 120s;
}
```

내장 simple broker는 단일 앱 인스턴스용입니다. 여러 서버로 늘릴 때는 broker relay 등을
도입해야 합니다. 저장 후 프로세스가 종료되면 실시간 전달은 누락될 수 있으나 REST로 복구됩니다.
채팅은 기존 API와 같은 8080 및 프록시 80/443을 사용하므로 별도 포트를 열지 않습니다.

## 수동 검증

### 나가기 / 재입장 / 중복 방 방지

- `DELETE /api/v1/chat/rooms/{roomId}/membership` (Bearer JWT): 요청자 목록에서만 숨깁니다.
  반복 호출해도 대화는 삭제되지 않으며 상대 목록은 유지됩니다.
- 방 생성 API에 같은 `recipientId`, `postType`, `postId`를 보내면 기존 방 ID를 반환하고 요청자만 재입장합니다.
  같은 게시물의 A→B, B→A는 동일한 방입니다. 두 사용자가 동시에 생성해도 사용자 행 잠금과 DB 고유 제약으로 방 생성을 보호합니다.
- 메시지를 보내면 양쪽 목록에 방을 다시 표시합니다. 기존 대화와 읽음 커서는 보존되므로 새 메시지는 상대에게 `unreadCount: 1`입니다.
- 나가기는 차단/권한 박탈이 아닙니다. 참여자는 숨긴 방의 이력 조회가 가능합니다.

나가기 커밋 후 해당 사용자의 모든 연결에서 그 방의 기존 메시지/읽음 구독으로 전달을 차단합니다.
개인 목록 큐는 유지됩니다. 숨긴 상태에서는 방 구독을 새로 만들 수 없습니다.
방 복원 후에도 예전 구독은 무효이며, 재입장 시 이전 구독을 UNSUBSCRIBE하고 **새 subscription ID**로
구독하거나 WebSocket을 재연결하세요. 단순 서버 구독 차단은 클라이언트 화면을 닫아주지는 않습니다.
이 처리는 현재 단일 서버 simple broker 범위이며 다중 서버에서는 무효화 이벤트도 서버 간 공유해야 합니다.

Android에서는 STOMP CONNECT 성공 후 `/user/queue/chat-rooms`를 구독하세요.
다음 이벤트는 DB 커밋 후 본인에게만 전달되는 목록 갱신 신호입니다(푸시 알림 아님).

```json
{"type":"ROOM_LIST_CHANGED","roomId":2}
```

이벤트를 받으면 `GET /api/v1/chat/rooms`를 다시 조회해 목록을 갱신합니다.
이벤트 도착 순서만으로 방을 추가/삭제하지 마세요. 나가기 성공 시 방 메시지/읽음 토픽 구독을 해제하고
읽음 전송을 중단하되 개인 목록 큐 구독은 유지합니다. 재진입 시 방 토픽을 다시 구독하고 이력/읽음 상태를 조회합니다.
재연결 및 앱 복귀 시에도 목록을 다시 조회하세요. 오프라인 이벤트는 보관되지 않습니다.

배포는 위의 게시물별 채팅 전환 SQL 절차를 따릅니다. 새 고유 제약은 `uk_chat_room_post_pair`입니다.
이전 중복 방은 대화 보존을 위해 자동 삭제/병합하지 않으며 게시물 없는 이전 방을 새 게시물 방으로 재사용하지 않습니다.

검증 순서: A/B 방 생성 → B 나가기 → A 목록 유지/B 목록 제외 → A 새 메시지 → B 목록 이벤트와 방 복원 →
B 이력에서 새 메시지 unreadCount=1 → B 읽음 전송 → A 읽음 이벤트 확인 → 양쪽 재생성 요청의 방 ID 동일 확인.

자동 테스트 및 실행 JAR 빌드(JDK 21):
```bash
./gradlew :finder-app:test :finder-domain:test :finder-app:bootJar
```
채팅 테스트는 JWT/방 권한과 Spring 메시징 채널을 통한 두 구독자의 JSON 수신을 검증합니다.
서비스 단위/브로커 테스트는 mock을 사용하며, ChatReadPersistenceTest는 별도 H2 DB에서
실제 JPA 저장·재조회·동시 읽음 갱신을 검증합니다. 개발 DB를 수정하지 않습니다.
실제 PostgreSQL 및 외부 프록시 연결은 아래 절차로 확인하세요.

회원 A/B/C로 로그인 → B가 작성한 게시물의 종류/ID로 A가 B 대상 방 생성 → A/B 양쪽 STOMP 구독 → A 발행 →
두 브라우저 동일 id 수신 → 새로고침 후 REST 이력 확인.
C의 해당 방 REST 조회/SEND/SUBSCRIBE는 거절돼야 합니다.
Refresh JWT, 만료 JWT, 토큰 없는 CONNECT와 /topic으로의 직접 SEND도 거절돼야 합니다.
Swagger는 REST만 다루므로 STOMP는 위 클라이언트로 테스트하세요.

게시물 P1/P2로 각각 방 생성 → 방 ID가 다름 → 같은 P1으로 A/B 역방향 요청 → 기존 P1 방 ID 재사용 →
P1에 메시지 전송 → 목록 맨 위에 P1 방/제목/마지막 내용/시각 확인 → 이력과 STOMP의 postId/postType 확인.
FOUND 10과 LOST 10도 별도 방이어야 합니다. 없는 게시물/작성자가 아닌 두 사람의 생성 요청은 거부돼야 합니다.

## Android 방 상세·상대 이름·목록 미읽음 배지

`GET /api/v1/chat/rooms?page=0` 목록의 각 방과 생성 응답에 다음 필드가 추가됩니다.
기존 필드와 목록 배열 형식은 유지됩니다.

- `otherUserName`: 로그인 사용자의 상대방 `User.name`. 이름 변경 시 조회에 반영하며,
  상대가 탈퇴하여 회원이 없으면 `탈퇴한 사용자`를 반환합니다. 별도 실명 인증 여부를 의미하지 않습니다.
- `unreadMessageCount`: **현재 사용자가 아직 읽지 않은 상대 메시지 총개수**(숫자, 없으면 0).
  본인이 보낸 메시지는 제외하고 해당 방의 본인 읽음 커서보다 큰 메시지를 집계합니다.
  기존 메시지별 `unreadCount`(상대 미확인 인원 수 0/1)와 다릅니다.

`GET /api/v1/chat/rooms/{roomId}`는 같은 방 객체를 `data`에 반환합니다(배열 아님).
Authorization Bearer ACCESS_TOKEN이 필요하고, 없는 방/비참여자는 기존 채팅 정책과 같이 403입니다.
이 API는 읽음 처리, 방 생성, 숨긴 방 복원을 하지 않습니다. 숨긴 방도 본인 참여 이력에 한해 조회되지만,
실시간 구독은 기존 재입장 절차가 필요합니다. 삭제된 게시글은 저장된 제목을 사용합니다.

추가 필드 예시:
```json
{
  "otherUserName": "채팅테스트B",
  "unreadMessageCount": 2
}
```

Postman 검증:
1. A/B 토큰으로 같은 방을 조회하여 otherUserName이 서로 반대 이름인지 확인합니다.
2. B가 두 메시지를 보내고 A가 한 메시지를 보내면 A의 unreadMessageCount=2, B=1입니다.
3. A가 B의 첫 메시지까지 읽음 요청을 보내면 A=1, 두 번째까지 읽으면 A=0입니다.
4. 목록과 단건 조회만 반복해도 숫자는 줄지 않아야 합니다. 다른 게시물 방은 독립 집계합니다.
5. C 토큰과 없는 roomId는 상세 조회가 403이어야 합니다.
6. ROOM_LIST_CHANGED 수신, 앱 복귀, 읽음 처리 후에는 목록을 재조회해 배지를 갱신합니다.
   푸시 클릭은 이 API의 사용 사례이며, 푸시 알림 발송 자체를 추가한 것은 아닙니다.

이번 추가에는 DB 컬럼 변경이나 데이터 전환 SQL이 필요하지 않습니다.
