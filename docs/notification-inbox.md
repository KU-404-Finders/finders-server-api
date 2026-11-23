# 알림함 API와 채팅·댓글·유사 게시글 푸시 정책

`FINDERS_NOTIFICATIONS_ENABLED=true`로 시작하면 알림함 API와 DB 워커가 활성화된다. 실제 Firebase 발송은 `FINDERS_PUSH_ENABLED=true`에서 수행한다. 기존 Android·iOS의 기기 등록과 채팅 푸시 필드를 그대로 사용한다. [DB 적용과 롤백](notification-queue.md)

## API

모든 요청에는 Access JWT가 필요하다. 응답은 공통 `ApiResponse`의 `data`에 담긴다. 사용자 범위는 JWT로 결정한다.

| 요청 | 입력 | 응답 데이터 |
| --- | --- | --- |
| `GET /api/v1/notifications` | `limit` 기본 20, 최대 100 | `items`, `snapshotSequence`, `nextBeforeSequence` |
| `GET /api/v1/notifications/unread-count` | 없음 | `count`는 미읽음 채팅방 수 + 미읽음 댓글·유사 게시글 알림 행 수 |
| `PATCH /api/v1/notifications/{id}/read` | 알림 UUID | 성공. 조회할 수 없는 알림은 404 |
| `PATCH /api/v1/notifications/read-all` | `{"throughSequence":120}` | `updated`는 변경한 개별 알림 수 |
| `PATCH /api/v1/notifications/read-target` | `{"roomId":42,"throughSequence":120}` | `updated` |
| `GET /api/v1/users/me/notification-settings` | 없음 | 알림 설정 |
| `PATCH /api/v1/users/me/notification-settings` | 변경할 설정 필드 | 변경 후 전체 알림 설정 |

알림 항목은 `id`, `type`(CHAT, COMMENT 또는 MATCH), `roomId`, `messageId`, `title`, `body`, `sequence`, `createdAt`, `readAt`, `unreadMessages`, `postType`, `postId`, `commentId`를 제공한다. 댓글에서는 채팅 ID가 null이고 게시글·댓글 ID를 사용한다. 채팅에서는 추가 댓글 대상 필드가 null이다. 채팅방의 미읽음 항목은 한 줄로 묶으며 본문과 메시지 ID는 그 묶음의 최신 메시지를 사용한다. 읽은 항목은 개별 이력으로 남는다. 나간 방과 양방향 차단 관계의 알림은 목록과 미읽음 개수에서 제외한다.

첫 응답의 `snapshotSequence`를 보관하고, 다음 페이지에서 `snapshotSequence`와 `beforeSequence=nextBeforeSequence`를 함께 보낸다. 다음 순번이 없으면 마지막 페이지다. 스냅샷은 새로 생성된 행의 범위를 제한하며, 읽음·차단·방 나가기 변화는 조회 시점 기준으로 반영한다.

전체·대상별 읽음에는 사용자가 본 `snapshotSequence`를 `throughSequence`로 보낸다. 더 늦게 생성된 알림은 미읽음으로 남는다. 단건 읽음은 채팅에서 선택한 미읽음 묶음의 순번까지 읽고, 댓글에서는 선택한 알림 한 건만 읽는다. `read-target`은 기존 채팅방 전용 요청을 유지한다. `read-all`은 두 종류 모두에 적용한다. 기존 채팅 읽음 요청도 확인한 메시지 ID까지 알림함에 반영한다.

## 설정 기본값과 동작

```json
{
  "chatEnabled": true,
  "commentEnabled": true,
  "similarItemEnabled": true,
  "similarityThreshold": 0.50,
  "quietHours": {"enabled": false, "start": "23:00", "end": "08:00", "timeZone": "Asia/Seoul"}
}
```

PATCH에서는 생략하거나 null로 보낸 필드를 유지한다. 유사 점수는 0.01~1.00 범위에서 소수 둘째 자리까지 허용한다. 방해 금지 시각은 초 단위까지 입력할 수 있으며 시작과 종료가 달라야 한다. 시간대는 IANA ID를 사용한다. 시작 시각은 포함하고 종료 시각은 제외한다. 자정을 넘는 구간도 지원한다.

발송 시점에 해당 종류의 푸시를 껐거나 방해 금지 시간에 해당하면 작업을 취소한다. 알림함 기록은 유지하고 해당 푸시는 나중에 다시 보내지 않는다. 댓글에는 `commentEnabled`가 적용된다. 유사 게시글에는 `similarItemEnabled`가 적용된다.

## 채팅 발송 판단

- 최초 발송 및 재시도 직전에 차단, 기기 재등록, 읽음, 방 나가기, 설정을 확인한다.
- 해당 방의 메시지 STOMP 구독이 있으면 푸시를 생략한다. 읽음 이벤트 전용 구독은 이 판단에서 제외한다.
- 메시지 구독마다 Redis 임대를 30초 부여하고 서버가 10초마다 유효한 구독을 갱신한다. 구독 해제, 연결 종료, 토큰 만료 확인, 방 나가기, 탈퇴 시 임대를 정리한다. 연결이 끊어진 사실을 서버가 아직 감지하지 못했다면 구독 상태가 잠시 남을 수 있다. Redis 조회가 실패하면 일반 발송 판단을 계속한다.
- 같은 방의 연속 메시지도 각각 발송 조건을 검사한다. 알림함에서는 같은 방의 미읽음 메시지를 한 줄로 묶는다.
- 푸시 제목은 발신자 이름과 채팅방에 저장된 게시글 제목을 사용한다. 제목이 없는 방에는 `이전 채팅`을 사용한다. 본문은 생략 기호 포함 최대 50 코드 포인트다.
- 서버는 구독으로 보고 있는 방을 추정한다. 기존 STOMP Simple Broker는 단일 서버 전제다. 여러 서버에서 운영할 때는 채팅 메시지 전달도 서버 간 공유해야 Redis 구독 상태에 따른 억제가 실제 수신과 일치한다.

외부 발송을 승인한 직후의 차단, 읽음, 연결 변경과 Firebase 호출 사이에는 짧은 경합 구간이 있다. 발송 직전 상태를 확인하더라도 이미 시작된 외부 호출은 취소할 수 없다.

## 댓글 알림과 앱 연동

- 새 분실물·습득물 댓글은 게시글 작성자에게 알린다. 본인 댓글은 제외한다.
- 다른 댓글 참여자에게는 발송하지 않는다. 댓글 수정은 새 알림을 만들지 않는다.
- 댓글마다 개별 항목으로 표시하며, 미읽음 댓글마다 count에 1을 더한다. unreadMessages는 미읽음 댓글에서 1, 읽은 댓글에서 0이다.
- 제목은 댓글 작성자 이름과 게시글 제목, 본문은 작성 시점 댓글의 최대 50 코드 포인트 미리보기다.
- 원본 댓글·게시글이 삭제되거나 발신자와 차단 관계면 목록과 미읽음 수에서 제외한다. 삭제된 대상의 대기 사건은 CANCELLED로 정리한다.
- 최초 발송과 재시도 직전에 읽음·삭제·차단·기기 등록 변경을 확인한다. 채팅방 구독 상태는 댓글 발송 판단에 사용하지 않는다.
- 댓글 푸시를 꺼도 알림함은 저장한다. 방해 금지로 생략한 푸시는 종료 후 재발송하지 않는다.

푸시 data는 Android·iOS 모두 아래 필드를 문자열로 받는다.

```json
{
  "type": "COMMENT",
  "postType": "LOST",
  "postId": "100",
  "commentId": "30",
  "title": "작성자 · 게시글 제목",
  "body": "댓글 내용"
}
```

postType은 LOST 또는 FOUND다. 클릭하면 해당 종류의 게시글로 이동하고, commentId는 앱에서 댓글 위치를 찾을 때 사용할 수 있다.
로컬 Android·iOS의 NotificationTarget은 COMMENT와 게시글 이동을 지원한다. 실제 배포 앱의 알림함 모델에도 nullable 채팅 ID와 추가 대상 필드를 반영해야 한다.
iOS는 APNs 표시용 alert와 sound를 전송한다. 댓글 푸시에는 aps.badge를 넣지 않으며 기존 채팅 메시지 기반 배지 값을 유지한다.
알림함의 미읽음 수와 iOS 채팅 메시지 배지는 기준이 다르다.

## 유사 게시글 알림

- 새 글이나 수정된 글의 AI 특징이 반영된 이벤트를 처리할 때, 기존 매칭 계산에서 반환하는 후보를 수신자 기준 점수 이상으로 거른다. 기본값은 0.50이며 일부 특징 추출이 실패해도 계산된 총점을 사용한다. 알림 평가는 조회 화면의 상위 10개 제한을 적용하지 않는다.
- 반대 종류의 활성 게시글 작성자에게만 알리고 같은 작성자와 양방향 차단 관계를 제외한다. 설정 점수 변경만으로 재평가하지 않는다. 수동 특징 재생성과 배포 전에 대기하던 특징 작업은 기존 매칭만 갱신한다.
- 분실 글과 습득 글 쌍을 한번만 기록한다. 한 번의 재계산에서 한 수신자의 여러 글이 조건을 만족하면 알림함 한 줄로 묶는다. 알림함 저장 시점에 쌍을 기록하므로 설정·방해 금지로 푸시를 생략해도 이후 같은 쌍을 다시 알리지 않는다.
- 알림을 누르면 재계산을 일으킨 상대 게시글을 연다. 알림함의 `type=MATCH`는 `postType`, `postId`, `ownPostType`, `ownPostIds`를 제공한다. `ownPostIds`는 활성 상태인 내 게시글 ID 배열이다. 알림함에 표시된 한 묶음은 단건 읽음 처리의 단위다. 상대 글이나 내 매칭 글 전체가 삭제·해결되면 조회와 푸시 대상에서 제외한다.
- 푸시에는 `type=MATCH`, `postType`, `postId`, `ownPostType`, `ownPostId`, `matchCount`, `title`, `body`가 문자열로 포함된다. `ownPostId`는 대표 ID이며 전체 내 글 목록은 알림함 API가 제공한다. iOS 푸시는 기존 채팅 배지 값을 유지한다.

## 통합 검증

폐기 가능한 로컬 PostgreSQL과 Redis를 준비한 뒤 실행한다. 아래 포트는 테스트 인스턴스의 실제 포트로 바꾼다.

```bash
NOTIFICATION_TEST_JDBC_URL=jdbc:postgresql://127.0.0.1:TEST_PG_PORT/postgres \
NOTIFICATION_TEST_REDIS_PORT=TEST_REDIS_PORT \
  ./gradlew test :finder-app:bootJar
```
