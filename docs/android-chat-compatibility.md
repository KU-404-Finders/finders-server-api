# 현재 Android 채팅 코드와 백엔드 호환

확인한 Android 소스: `/Users/jaewon/Downloads/finders-android-develop`.
이 문서는 해당 소스의 현재 구현을 기준으로 작성했습니다. Android 파일 자체는 수정하지 않았습니다.

## 현재 Android 동작

- `network/ChatModels.kt`: 생성 요청은 recipientId만 포함합니다. 방 응답은 id/creatorId/recipientId/createdAt,
  메시지 응답은 id/roomId/senderId/content/createdAt만 정의합니다.
- `network/ChatApiService.kt`: 생성, 목록, 이력 API를 호출합니다. 목록은 `data: [...]` 형식을 기대합니다.
- `ui/chat/viewmodel/ChatViewModel.kt`: 목록을 서버 순서대로 보관하고 이력/실시간 메시지는 ID로 중복 제거해 정렬합니다.
  게시물 상세에서 상대 ID만 받아 방을 생성합니다.
- `network/ChatStompClient.kt`: 방 메시지 토픽과 개인 오류 큐를 구독합니다. 읽음 토픽/개인 방 목록 큐는 구독하지 않습니다.
- `ui/chat/screen/ChatListScreen.kt`: 제목은 `채팅방 #번호`, 미리보기는 고정 문구,
  시간은 **방 생성 시각** createdAt을 표시합니다.
- `ui/chat/screen/ChatRoomScreen.kt`: 제목은 `1:1 채팅`, 본문 위에 방 번호를 표시합니다.
  메시지 createdAt을 표시하지만 읽음 숫자 표시와 읽음 요청은 없습니다.
- `ui/navigation/MainNavGraph.kt`: 게시물 상세에 post.id/post.type이 있지만 createRoom에는 전달하지 않습니다.

따라서 백엔드 읽음 기능은 구현되어 있으나 이 Android 소스에는 읽음 연동이 아직 없습니다.
방 화면을 뒤로 나가면 WebSocket만 종료되며 DELETE membership(방 숨김)을 호출하지 않습니다.

## 백엔드에서 맞춘 부분

기존 API 경로, 기존 필드의 이름·타입, 목록의 배열 형태를 유지합니다.
Gson 기본 설정은 응답의 추가 필드를 무시하므로 메타데이터 추가만으로 기존 DTO 파싱을 깨뜨리지 않습니다.
메시지 전송 STOMP destination과 `{"content":"..."}` 본문도 그대로입니다.

| 생성 요청 | 처리 |
| --- | --- |
| `{"recipientId":2}` | 구버전 일반 채팅. 두 회원의 게시물 없는 가장 오래된 방을 재사용하거나 생성 |
| `{"recipientId":2,"postType":"FOUND","postId":10}` | 습득물 10번 전용 채팅. 같은 게시물/두 회원의 방 재사용 |
| `{"recipientId":2,"postType":"LOST","postId":10}` | 분실물 10번 전용 채팅. 습득물 10번과 별도 방 |
| postType/postId 중 하나만 전달 | 잘못된 게시물 연결을 방지하기 위해 400 |

두 유형 모두 생성 요청을 역방향으로 보내거나 동시에 보내도 기존 방을 재사용합니다.
일반 방과 게시물 방은 별개이며, 서버가 상대 ID만으로 게시물을 추측하지 않습니다.
기존 DB의 제약/새 열 변경 SQL은 [채팅 배포 절차](chat-stomp.md#설정--배포)를 따릅니다.

## Android에서 새 기능을 표시하려면

### 1. 게시물별 방 생성

`ChatModels.kt`의 생성 요청에 필드를 추가합니다. 기존 일반 방 생성 호출도 유지하려면 아래처럼 nullable로 둘 수 있습니다.

```kotlin
data class CreateChatRoomRequest(
    val recipientId: Long,
    val postType: String? = null,
    val postId: Long? = null,
)
```

`MainNavGraph.kt`의 게시물 상세 onChatClick에서 `post.id.toLongOrNull()`을 검증한 다음
`post.type.name`과 게시물 ID를 `ChatViewModel.createRoom`까지 넘기고 최종 요청에 두 값을 넣습니다.
현재 전달하는 recipientId는 그대로 게시물 작성자의 회원 ID입니다.
두 값을 넘기지 않은 상태에서는 백엔드가 호환용 일반 방을 만듭니다.

### 2. 목록 제목·미리보기·시각

`ChatRoomResponse`에는 기존 네 필드를 유지하고 다음 nullable 필드를 추가합니다.

```kotlin
val postType: String? = null,
val postId: Long? = null,
val postTitle: String? = null,
val roomName: String? = null,
val lastMessageId: Long? = null,
val lastMessage: String? = null,
val lastMessageAt: String? = null,
val lastMessageSenderId: Long? = null,
```

`ChatListScreen.kt`는 아래 값으로 표시합니다.

- 제목: `room.roomName ?: "채팅방 #${room.id}"`
- 미리보기: `room.lastMessage ?: "첫 메시지를 보내보세요."`
- 시각: `room.lastMessageAt ?: room.createdAt` (UTC ISO-8601을 기기 시간대로 변환)
- 정렬: 서버가 최신 활동순으로 반환하므로 현재 `rooms = body.data.orEmpty()`를 유지합니다.

createdAt은 방 생성 시각이며 메시지 전송 시각으로 의미를 바꾸지 않습니다.
방 화면 제목도 바꾸려면 선택한 방 정보의 roomName을 ChatRoomScreen에 전달하세요.

### 3. 메시지와 읽음

`ChatMessageResponse`에 `postType: String?`, `postId: Long?`, `unreadCount: Int`를 추가합니다.
기존 메시지의 createdAt은 그대로 그 메시지의 전송 시각입니다.

읽음 연동은 방 메시지와 별개로 `/topic/chat/rooms/{roomId}/read`를 구독하고,
화면에서 실제 확인한 마지막 메시지 ID로 `PATCH /api/v1/chat/rooms/{roomId}/read`를 호출합니다.
자세한 요청/수신 DTO 및 누적 읽음 커서 적용은 [읽음 안내](chat-stomp.md#읽음-처리-메시지-옆의-1-없애기)를 따릅니다.
메시지를 받았다는 이유만으로 서버가 자동 읽음 처리하면 실제 화면 확인과 구분할 수 없으므로 자동 처리하지 않습니다.

### 4. 목록 실시간 갱신

현재 앱은 목록 화면 진입 시 GET으로 갱신합니다. 목록을 보고 있을 때도 즉시 반영하려면
`/user/queue/chat-rooms`를 구독하고 ROOM_LIST_CHANGED 이벤트에서 목록을 재조회하세요.
앱 복귀/재연결 때도 GET으로 갱신해야 오프라인 중 놓친 변경을 복구합니다.

## 검증 범위

백엔드 HTTP 테스트는 기존 recipientId 단독 JSON과 게시물 정보 포함 JSON 모두의 요청 처리를 확인합니다.
목록 data가 배열이고 기존 필드와 새 미리보기 필드가 함께 반환되는지도 확인합니다.
JPA 테스트는 일반 방/게시물 방의 분리, 역방향/동시 생성 재사용, 게시물 정보 반쪽 요청 거절을 검증합니다.
Android 빌드·실기기 화면 검증은 이 백엔드 테스트에 포함되지 않습니다.
