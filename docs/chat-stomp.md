# STOMP 실시간 채팅

기존 회원 간 1:1 텍스트 채팅. 방 참여자는 생성자와 recipientId 두 명으로 고정됩니다.
동일한 두 회원 사이에도 새 방을 만들 수 있으므로 생성 응답의 id를 보관해 재사용하세요.
그룹 채팅, 읽음 표시, 첨부파일, 방 나가기/삭제, 분실물 게시글 연결은 이번 범위에 없습니다.

## REST (Authorization: Bearer ACCESS_TOKEN 필요)

- POST /api/v1/chat/rooms — {"recipientId": 2}, data에 id/creatorId/recipientId/createdAt 반환
- GET /api/v1/chat/rooms?page=0 — 본인 방, 페이지당 50개, ID 내림차순
- GET /api/v1/chat/rooms/{id}/messages?size=50&beforeId=100 — 최신순, size 1~100
  최초 요청은 beforeId 생략. 다음 요청은 직전 결과의 가장 작은 id 사용.
  없는 방/다른 사람의 방은 접근 금지입니다.
- 공통 응답은 기존 ApiResponse 형식입니다.

## WebSocket

네이티브 WebSocket /ws/chat (SockJS 미사용).
STOMP CONNECT 헤더 Authorization에 기존 로그인 API의 ACCESS JWT를 넣습니다.
HTTP Upgrade는 공개지만 CONNECT/SEND/SUBSCRIBE는 서버에서 검증합니다.
URL 쿼리 파라미터로 JWT를 전달하지 마세요.

- 연결: ws://localhost:8080/ws/chat (HTTPS 서비스는 wss://도메인/ws/chat)
- 구독: /topic/chat/rooms/{roomId}
- 발행: /app/chat/rooms/{roomId}/messages
- 본문: {"content":"안녕하세요"}
- 수신: {"id":1,"roomId":1,"senderId":1,"content":"안녕하세요","createdAt":"..."}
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

## 설정 / 배포

CHAT_ALLOWED_ORIGINS=http://localhost:3000,http://localhost:5173
실제 웹 Origin(스킴+호스트+포트)을 쉼표로 설정하세요. 기본은 위 개발 Origin만 허용합니다.
이 설정은 WebSocket Origin 검사이며 REST의 CORS 설정을 대신하지 않습니다.
기존 docker-compose.home.yml은 finders-server의 env_file로 .env를 읽으므로
배포 서버 .env에 CHAT_ALLOWED_ORIGINS를 넣고 앱 컨테이너를 재생성하세요.
기존 Traefik 프록시는 WebSocket Upgrade를 지원하므로 별도 Nginx 설치는 필요 없습니다.

새 JPA 테이블 chat_rooms, chat_messages는 현재 프로젝트 ddl-auto:update 설정으로 생성됩니다.
운영에서 validate를 쓰는 경우 별도 스키마 마이그레이션 후 배포해야 합니다.
방의 회원 ID는 FK가 아닌 스칼라 ID이며 회원 탈퇴 시 메시지는 보존됩니다.
기존 소켓 구독의 탈퇴 처리/즉시 로그아웃 토큰 폐기는 별도 기능입니다.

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

자동 테스트 및 실행 JAR 빌드(JDK 21):
```bash
./gradlew :finder-app:test :finder-domain:test :finder-app:bootJar
```
채팅 테스트는 JWT/방 권한과 Spring 메시징 채널을 통한 두 구독자의 JSON 수신을 검증합니다.
테스트의 ChatService/저장소는 mock이므로 실제 PostgreSQL 저장과 외부 프록시 연결은 아래 절차로 확인하세요.

회원 A/B/C로 로그인 → A가 B를 대상으로 방 생성 → A/B 양쪽 STOMP 구독 → A 발행 →
두 브라우저 동일 id 수신 → 새로고침 후 REST 이력 확인.
C의 해당 방 REST 조회/SEND/SUBSCRIBE는 거절돼야 합니다.
Refresh JWT, 만료 JWT, 토큰 없는 CONNECT와 /topic으로의 직접 SEND도 거절돼야 합니다.
Swagger는 REST만 다루므로 STOMP는 위 클라이언트로 테스트하세요.
