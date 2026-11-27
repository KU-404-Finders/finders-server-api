# 새 채팅 푸시 알림

이 문서의 메모리 기반 흐름은 기본/기존 모드의 동작이다.
[DB 기반 알림 처리](notification-queue.md)는 별도 설정으로 활성화하며,
[알림 확장 설계](notification-design.md)에 단계별 범위와 앱 작업 보류사항을 정리한다.

## 범위와 흐름

기기 등록·해제와 새 채팅 알림을 지원한다. 댓글·매칭 결과 알림과 앱 내 알림 목록은 포함하지 않는다.

`ChatService.send` → `ChatMessageSent` → 커밋 후 `ChatPushListener` → 별도 스케줄러에서
`PushTargets` 조회 → 기기별 `FcmPushSender` 호출 순서다. 롤백되거나 트랜잭션 밖에서 발행된 이벤트는 처리하지 않는다.
기기 조회/삭제는 각각 독립된 짧은 트랜잭션에서 수행하며, Firebase 호출 중 DB 트랜잭션은 유지하지 않는다.
최초 발송 및 재시도 직전에 양방향 차단 관계를 확인하고, 차단된 경우 발송하지 않는다.
기본 정책은 상대방의 모든 Android/iOS 기기에 발송하는 것이다. 현재 보고 있는 채팅방 알림 생략은 구현하지 않았다.

## API 및 Android/iOS 계약

JWT가 필요하며 사용자는 JWT의 이메일로 결정한다. 공통 `ApiResponse`를 유지한다.

| 요청 | 의미 |
| --- | --- |
| `PUT /api/v1/users/me/push-devices` | `{"platform":"ANDROID","installationId":"FID"}` 등록/갱신 |
| `DELETE /api/v1/users/me/push-devices/{installationId}` | 현재 사용자의 연결만 해제, 반복 요청도 200 |

iOS는 같은 PUT 요청에 `{"platform":"IOS","installationId":"registered-FID"}`를 보낸다.
경로·필드·성공 응답은 Android와 동일하며 iOS도 로그아웃 전 JWT가 유효할 때 DELETE한다.

식별자는 Firebase에 등록한 뒤 `onRegistered(installationId)`로 받은 FID다.
iOS는 `messaging(_:didReceiveRegistration:)` 콜백 값을 사용한다.
기존 `getToken()`/`onNewToken()`의 등록 토큰과 혼용하지 않는다. 서버는 Admin Java SDK 9.11.0의 `setFid`를 사용한다.
설치 식별자는 공백이 아닌 최대 255자다. 한 FID는 한 사용자에게 연결되며 새 계정 등록 시 소유자가 변경된다.
탈퇴 시 기기 연결부터 삭제한다.

Android payload는 `notification` 없는 data 메시지이며 다음 값을 문자열로 보낸다.

```json
{"type":"CHAT","recipientUserId":"42","roomId":"123","messageId":"456","title":"새 채팅 메시지","body":"메시지 미리보기"}
```

`recipientUserId`는 이 채팅 알림의 수신자 사용자 ID다.
본문은 최대 120 코드 포인트와 생략 기호이며 이모지의 서로게이트 쌍을 자르지 않는다.
우선순위는 HIGH다. Firebase 요청 수락은 기기 표시 완료를 뜻하지 않는다.
앱은 권한 요청, 로그인 상태 확인, 표시와 클릭 후 채팅방 이동을 담당한다.
Android의 `SERVER_SYNC_ENABLED` 활성화 및 같은 서버/Firebase 프로젝트 사용 확인은 별도 앱 작업이다.

### iOS 팀 연동

iOS에도 동일한 data 필드(`type`, `recipientUserId`, `roomId`, `messageId`, `title`, `body`)를 전달하고,
추가로 APNs `aps.alert.title/body`, `aps.sound=default`, `apns-push-type=alert`, `apns-priority=10`을 지정한다.
백그라운드의 표시용 알림이며 silent/background-only push가 아니다. `aps.badge`에는 받는 사람의 전체
미읽음 메시지 수(`ChatMessageRepository.countUnreadForUser`)를 넣어 앱 아이콘 배지로 쓴다.
읽음 처리 뒤에는 서버가 배지를 다시 보내지 않으므로, 앱이 실행 중일 때 목록의 `unreadMessageCount`
합계로 아이콘 배지를 맞추는 것은 iOS 앱 담당이다.
클릭 시 `userInfo`의 `type=CHAT`, `roomId`로 이동하고, 포그라운드 표시 여부는 iOS 앱에서 처리한다.
DB 큐는 발송 시점에 미읽음 메시지 수를 다시 조회한다. Android/iOS의 중복 표시 제거는 추후 개발로 보류한다.

- Android와 같은 Firebase 프로젝트에 iOS 앱을 등록하고 APNs 인증 키를 연결한다.
- 앱에서 FID 기반 FCM 등록을 완료한 콜백의 식별자를 보낸다. APNs device token이나
  기존 FCM registration token, FCM 등록을 마치지 않은 단순 Installations ID를 대신 보내지 않는다.
- 알림 권한·APNs 등록·Firebase 설정·로그인/로그아웃 시 기기 동기화는 iOS 팀 담당이다.
- APNs 인증 오류는 REJECTED로 처리하고 기기 연결을 삭제하지 않는다. 콘솔의 APNs 설정을 확인한다.
- OS가 표시하는 iOS 알림은 앱의 로그아웃 검사보다 먼저 표시될 수 있다. 서버 해제를 반드시 연동하고,
  해제 전에 이미 진행 중이거나 APNs에 접수된 알림은 취소되지 않는다는 점을 실기기에서 확인한다.

참고: [Firebase Apple 등록](https://firebase.google.com/docs/cloud-messaging/ios/get-started),
[Firebase APNs 메시지 설정](https://firebase.google.com/docs/reference/admin/java/reference/com/google/firebase/messaging/ApnsConfig).

### 기존 PostgreSQL 스키마 확장

기존 `push_devices.platform`에는 ANDROID만 허용하는 CHECK가 남아 있을 수 있다.
`ddl-auto:update`만으로 이 제약이 변경된다고 가정하지 않는다. 기존 DB에서는 대상 확인 후
`deploy/sql/20261104-ios-push-platform.sql`을 먼저 적용한다. 이 SQL은 platform 단일 컬럼의 CHECK를
ANDROID/IOS 허용 제약으로 교체하며 반복 실행 가능하다. 테이블이 없으면 건너뛰고 새 앱의 JPA 생성에 맡긴다.
운영 DB에는 자동 실행하지 않는다. 기존 코드로 돌아가야 할 때는 체크 제약을 축소하지 않아도
기존 Android 요청을 계속 받을 수 있으나, IOS 데이터가 있는 상태에서 구버전 enum을 조회하면 실패할 수 있으므로
롤백 전 iOS 연결 처리 방침이 필요하다.

## 실패·재시도와 한계

- 메시지 최초 발송 포함 최대 3회. `UNAVAILABLE`, `INTERNAL`, `QUOTA_EXCEEDED`는 60초, 120초 후 재시도한다.
- `UNREGISTERED`만 해당 연결을 정리한다. `INVALID_ARGUMENT`나 프로젝트/권한 오류는 삭제하지 않고 종료한다.
- 재시도 전 등록 ID·소유자·수정 시각을 재확인한다. 정리도 같은 조건으로 삭제해 재등록된 연결을 보호한다.
  업서트 갱신 시각은 PostgreSQL `clock_timestamp()`를 사용한다.
- 스케줄러 2개 스레드, 실행/대기/재시도 작업 합계 최대 100개. 포화·종료 시 작업을 버리고 경고 로그를 남긴다.
- 기기별 예외와 스케줄 등록 실패는 격리한다. 저장된 채팅의 성공 여부를 뒤집지 않는다.
- 이벤트와 재시도는 메모리 기반이다. 프로세스 종료·포화 시 유실될 수 있고 영속 outbox는 없다.
- 일시 오류 재시도는 중복 수신 가능성이 있다. `messageId`는 전달하지만 앱 중복 제거는 별도다.
- 발송 직전 등록 확인과 외부 네트워크 호출은 원자적이지 않다. 이미 진행 중인 발송은 로그아웃으로 취소할 수 없다.
  앱의 로그인 상태 검사와 서버 연결 해제를 함께 사용한다.
- FID·메시지 본문·사용자 이메일·SDK 예외 원문·자격 증명은 발송 로그에 남기지 않는다.

## 환경과 운영 준비

기본은 `FINDERS_PUSH_ENABLED=false`이며 이때 Firebase/발송 listener/scheduler는 생성하지 않는다.
활성화 시 다음 값을 서버 실행 환경에 설정한다.

```dotenv
FINDERS_PUSH_ENABLED=true
FIREBASE_PROJECT_ID=your-project-id
GOOGLE_APPLICATION_CREDENTIALS=/path/outside/repository/firebase-service-account.json
```

Android와 같은 프로젝트에서 Cloud Messaging API 활성화 및 서비스 계정 발송 권한을 확인한다.
JSON 키를 저장소나 이미지에 포함하지 않는다. 초기화 성공만으로 발송 권한이 검증되는 것은 아니다.

홈서버 `finders-server`는 `.env`를 전달하고, Compose는 다음 디렉터리를 읽기 전용 마운트한다.
배포 디렉터리에 `secrets/firebase/service-account.json`을 별도로 준비하고 컨테이너 UID가 읽을 수 있게 한다.
키는 Git/이미지에 포함하지 않으며 로컬 저장소의 `/secrets/`도 Git 제외한다.

```yaml
volumes:
  - ./uploads:/app/uploads
  - ./secrets/firebase:/run/secrets/firebase:ro
```

컨테이너 환경의 `GOOGLE_APPLICATION_CREDENTIALS`는 `/run/secrets/firebase/service-account.json`으로 지정한다.
푸시를 끈 환경에서는 키를 준비하지 않아도 된다. 기존 배포 환경에도 변경된 Compose 파일이 반영돼야 한다.
이 문서는 배포 준비 가이드이며 운영 마운트·키 복사·배포를 실행하지 않는다.

## 검증

```bash
./gradlew :finder-app:test --tests 'com.finders.app.push.*' \
  :finder-domain:test --tests 'com.finders.domain.push.*' --tests 'com.finders.domain.chat.ChatServiceTest' \
  :finder-external:test --tests 'com.finders.external.push.*'
```

기본 영속성 테스트는 격리 H2를 사용한다. 네이티브 업서트와 동시 등록까지 확인하려면
`PUSH_TEST_JDBC_URL`을 **폐기 가능한 전용 PostgreSQL DB**로 지정한다. 테스트는 해당 DB에 create-drop을 수행하므로
개발/운영 DB를 지정하지 않는다. 이 테스트는 사용자 `postgres`, 비밀번호 없는 격리 테스트 컨테이너만을 전제로 한다.

실기기 확인: A/B 각 로그인 및 FID 등록 → A의 STOMP 채팅 발송 → B 기기 수신/클릭 → 반대 방향 발송.
포그라운드/백그라운드/프로세스 종료, 권한 거부, 여러 기기, 로그아웃·계정 전환도 확인한다.
강제 중지는 일반 프로세스 종료와 구분하며 OS/FCM 제한으로 즉시 수신을 보장하지 않는다.
운영 DB/실제 Firebase 권한/기기 수신은 단위 테스트로 증명되지 않는다.
