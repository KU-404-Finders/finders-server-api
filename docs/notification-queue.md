# DB 기반 알림 처리

## 구현 범위

채팅·댓글·유사 게시글의 원본 사건, 알림함 행, 기기별 발송 작업을 PostgreSQL에 저장한다.
알림함 HTTP API, 읽음, 설정, 채팅방별 묶음 및 푸시 정책은 [알림함 API](notification-inbox.md)에 있다.
Android/iOS 코드는 바꾸지 않는다. 기존 `type=CHAT`, `roomId`, `messageId`, `title`, `body` payload를 유지한다.
새로 기록한 채팅 알림 제목은 발신자 이름과 저장된 채팅방 제목을 사용한다. 미리보기에는 생략 기호를 포함해 최대 50 코드 포인트를 넣는다.

## 처리와 트랜잭션

1. `ChatService.send`가 메시지를 저장하고 기존 `ChatMessageSent`를 발행한다.
2. 새 모드의 동기 `ChatNotificationRecorder`가 같은 트랜잭션에서 사건을 기록한다.
   `NotificationStore.appendChat`의 MANDATORY 전파는 트랜잭션 밖 호출을 거부한다.
3. 사건 워커가 커밋된 작업을 선점한다. 차단 여부를 확인하고 알림함 행과 기기별 작업을 함께 저장한다.
4. 발송 워커가 작업을 선점하고 트랜잭션을 끝낸다. 차단·등록 변경·선점 유효성을 재확인하고 Firebase를 호출한다.
5. 새 짧은 트랜잭션에서 결과를 저장한다. UNREGISTERED의 기기 정리는 같은 결과 저장 트랜잭션에서 수행한다.

원본 저장과 사건 기록 중 하나가 실패하면 원본도 롤백한다. 원본 커밋 후 알림 생성이나 Firebase 실패는 원본을 롤백하지 않는다.
`NotificationWorker`는 NOT_SUPPORTED로 호출자의 트랜잭션도 일시 중단한다. 외부 호출 중 DB 트랜잭션을 잡지 않는다.

## 테이블과 상태

| 테이블 | 역할 | 상태 |
| --- | --- | --- |
| notification_events | 원본 사건, CHAT:messageId / COMMENT:postType:commentId 유일 키 | PENDING → PROCESSING → DONE / RETRY / CANCELLED / FAILED |
| notifications | 사건당 1개의 알림함 행, event_id 유일 키 | 읽음 시각, 사용자별 순번, version=1 |
| notification_deliveries | 알림+기기당 1개 작업, 기기/등록 수정 시각 스냅샷 | PENDING → PROCESSING → SENT / RETRY / UNREGISTERED / REJECTED / CANCELLED / FAILED |

개별 사건당 한 행을 저장하고, 알림함 조회에서 같은 방의 미읽음 메시지를 한 줄로 묶는다. 댓글은 한 건씩 표시한다.
알림이 저장될 때 등록돼 있는 기기를 스냅샷으로 사용한다. 기기가 없어도 알림함은 저장하고 발송 작업은 만들지 않는다.
나중에 로그인한 새 기기에 이미 생성된 알림 전체를 자동 재발송하지 않는다.
수신자나 발신자의 탈퇴 시 FK cascade로 관련 사건·알림·발송 작업을 정리한다.

여러 워커는 `FOR UPDATE SKIP LOCKED`로 작업을 선점한다. 임대 시각은 PostgreSQL을 기준으로 한다.
선점 토큰과 유효 시간이 맞는 워커만 결과를 쓸 수 있다. 마지막 시도 중 종료된 작업도 임대 만료 후 FAILED로 정리한다.
일반 재시도는 60초, 120초 후이며 발송 시도 기본 최대 3회, 사건 생성은 기본 최대 5회다.
다음 재시도 시각·횟수가 DB에 있으므로 재시작 후에도 유지된다.
시도 한도를 낮춘 경우 이미 한도를 넘은 대기 작업도 FAILED가 된다. 만료 정리도 배치 크기 이내로 수행한다.

오래된 워커의 무효 기기 응답으로 새 등록을 지우지 않게, 현재 작업 선점과 기기 ID·사용자·FID·플랫폼·등록 수정 시각을 확인한다.
타임아웃/일시 오류는 재시도하고 영구 거부는 REJECTED로 남긴다. 재시도가 소진돼도 알림함은 남는다.
FAILED를 자동으로 무한 재시도하거나 운영자 재시도 API를 제공하지 않는다.

Firebase 수락 뒤 성공 기록 전에 종료되면 중복 푸시가 갈 수 있다. 합의에 따라 허용하며 앱 중복 제거는 추후 개발이다.
이미 시작된 외부 호출을 로그아웃·차단으로 취소할 수는 없다. 발송 직전 확인은 네트워크 호출과 원자적이지 않다.
작업/알림 번호와 안전한 오류 코드만 기록하고, FID·본문·이메일·예외 원문은 워커 로그에 남기지 않는다.
장기 보존/삭제 주기는 후속 운영 정책이며 자동 삭제는 아직 구현하지 않았다.

## 설정과 전환

| FINDERS_NOTIFICATIONS_ENABLED | FINDERS_PUSH_ENABLED | 동작 |
| --- | --- | --- |
| false (기본) | false | 기존과 같이 푸시 꺼짐, 새 사건 기록 없음 |
| false | true | 기존 메모리 기반 채팅 푸시 |
| true | false | DB 사건·알림·발송 작업 저장, Firebase 발송은 일시 중지 |
| true | true | DB 기반 저장·기기별 발송·재시도 |

기존 listener와 scheduler는 새 모드에서 생성하지 않으므로 같은 사건을 두 경로가 동시에 보내지 않는다.
푸시만 다시 켜면 보관된 발송 대기 작업이 처리된다. 반면 새 모드를 끈 동안 발생한 과거 채팅은 소급 생성하지 않는다.

YAML 설정은 `notifications.batch-size=20`, `lease-seconds=300`, `event-attempts=5`,
`delivery-attempts=3`, `poll-delay-ms=1000`, `initial-delay-ms=10000`이다.
이 값들은 Spring 환경 변수/설정으로 변경 가능하다. 배치 1~100, 임대 30~3600초, 시도 1~10회를 검증한다.
스케줄러는 사건 생성/발송 두 작업에 2개 스레드를 사용하며 재시도를 메모리 타이머에 쌓지 않는다.
임대 시간은 외부 SDK의 실제 최대 요청 시간보다 충분히 길게 유지한다. 임대보다 외부 호출이 오래 걸리면 중복 가능성이 늘어난다.

### 스키마 적용

새 모드를 명시적으로 켜고 서버를 시작하면, 일반 JPA 테이블 준비 후 별도 Flyway 이력
`flyway_notification_schema_history`로 `db/notification-migration/V1__durable_chat_notifications.sql`을 적용한다.
기존 앱/AI의 migration 이력은 변경하지 않는다. Flyway clean은 꺼져 있고, 재시작 때 checksum을 검증한다.
알림 생성 listener와 워커는 스키마 준비 완료 후에만 등록된다. 적용 실패 시 서버 시작을 실패 처리한다.

V2는 기존 알림에 사용자별 순번을 부여하고, 이미 읽은 채팅 메시지의 알림을 읽음으로 채운다.
V3는 채팅방별 발송 간격을 관리하던 테이블을 제거한다. 기존 워커를 중지한 뒤 새 버전으로 시작한다.
동명 테이블을 수동으로 미리 만들고 Flyway 이력 없이 시작하면 충돌하므로 실제 적용은 이 전용 migration 경로로 한다.
기존 iOS 플랫폼 제약 확장 SQL은 별개이며 이 migration이 자동 대체하지 않는다.

V4는 기존 채팅 데이터를 유지하면서 댓글 대상 컬럼과 CHAT/COMMENT별 제약을 추가한다.
기능이 켜진 새 서버 시작 시 자동 적용한다. 과거 댓글은 소급해서 사건을 만들지 않는다.
댓글 사건이 저장된 뒤에는 CHAT 전용 구버전 워커로 돌아가지 않는다. 롤백이 필요하면 FINDERS_NOTIFICATIONS_ENABLED=false로 기존 채팅 경로를 선택하고 댓글 지원 버전으로 복구한다.

권장 전환 순서:

1. 기존 앱 서버를 중지해 오래된 메모리 작업과 전환 경계를 정리한다.
2. 새 버전과 `FINDERS_NOTIFICATIONS_ENABLED=true`로 시작한다. 필요하면 PUSH=false로 먼저 DB 저장을 확인한다.
3. migration/사건 기록/알림 생성 확인 후 Firebase 설정과 PUSH=true로 실제 발송을 검증한다.
4. 롤백은 서버 중지 후 NOTIFICATIONS=false로 기존 경로를 선택한다. 새 테이블은 삭제하거나 역마이그레이션하지 않는다.

V2 적용 후 롤백은 현재 서버에서 NOTIFICATIONS=false로 기존 경로를 선택한다. V1 전용 워커가 V2 스키마에 쓰지 않도록 한다.
롤백 중에는 DB 대기 작업이 처리되지 않는다. 재활성화하면 이전 미완료 작업이 재개된다.
롤백 중 기존 경로로 보낸 채팅은 DB 알림함에 소급 채우지 않는다. 무리한 상태 초기화는 중복 푸시를 만들 수 있다.

## 댓글 버전 홈서버 적용

1. 댓글 변경이 main에 반영된 뒤 GitHub Actions의 CI/CD Pipeline 배포를 완료한다. 서버 이미지 digest를 배포 요약과 대조한다.
2. /home/hyungyu/services/finders/.env에서 FINDERS_NOTIFICATIONS_ENABLED=true를 유지한다. 실기기 푸시에는 기존 FINDERS_PUSH_ENABLED=true와 Firebase 키 설정을 사용한다.
3. 환경 변수를 바꿨다면 배포 workflow로 컨테이너를 재생성한다. 현 배포는 compose.yaml과 compose.ai.yaml을 함께 사용하므로 기본 Compose 파일만으로 재생성하지 않는다.
4. 서버 health와 전용 Flyway 이력의 V4 성공을 확인한다. V4 SQL을 운영 DB에서 수동 실행하지 않는다.
5. 서로 다른 두 계정으로 분실물·습득물에 새 댓글을 작성해 작성자의 알림함, 미읽음 수, 단건 읽음과 실제 푸시 수신을 확인한다. 본인 댓글과 commentEnabled=false도 함께 확인한다.

홈서버에서 비밀값 없이 확인할 수 있는 명령이다.

```bash
docker inspect finders-server --format '{{range .Config.Env}}{{println .}}{{end}}' \
  | grep -E '^FINDERS_(NOTIFICATIONS|PUSH)_ENABLED='
curl -fsS https://finders.hyungyu.dev/actuator/health

docker exec finders-db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT version,success FROM flyway_notification_schema_history ORDER BY installed_rank;"'
```

API 경로는 채팅 알림과 동일하므로 OpenAPI 경로 존재만으로 댓글 버전 배포를 확인할 수 없다.
이미지 digest, V4 이력과 실제 댓글 생성 결과를 함께 확인한다.

## 유사 게시글 알림 홈서버 적용

1. 기존 GitHub Actions 배포로 새 서버 이미지를 적용한다. AI 특징 추출은 기존 `features` 프로필과 AI 서비스가 실행되어 있어야 하고, 알림 모드는 `FINDERS_NOTIFICATIONS_ENABLED=true`를 사용한다. 실제 기기 발송은 기존 `FINDERS_PUSH_ENABLED=true`와 Firebase 설정을 사용한다.
2. 서버 health 및 Flyway 이력의 `flyway_feature_schema_history` V3와 `flyway_notification_schema_history` V5 성공을 확인한다. 두 SQL은 각 기능이 켜진 새 서버가 시작할 때 자동 적용된다.
3. 두 계정으로 활성 상태 분실 글과 새 습득 글을 준비한 뒤, 조건을 만족한 경우 기존 글 작성자의 알림함과 기기 수신을 확인한다. 상대 글 이동, 같은 쌍 재알림 방지, 방해 금지 중 알림함 저장을 확인한다.
4. 이미지 롤백 시 유사 게시글 알림이 이미 생성된 DB를 CHAT/COMMENT 전용 워커로 처리하지 않도록 알림 모드를 끈 뒤 복구한다. 적용된 마이그레이션과 게시글 쌍 기록은 보존한다.

## 검증과 운영 확인

```bash
./gradlew :finder-domain:test --tests 'com.finders.domain.notification.NotificationWorkerTest' \
  :finder-app:test --tests 'com.finders.app.notification.NotificationModeTest' --tests 'com.finders.app.notification.NotificationControllerTest'
```

PostgreSQL 테스트는 `NOTIFICATION_TEST_JDBC_URL`을 명시해야 실행한다. 테스트는 전용 스키마를 만들고
JPA create-drop, 임시 트리거로 장애 주입 등을 수행하므로 **폐기 가능한 PostgreSQL 전용 DB**만 사용한다.
사용자 postgres/비밀번호 없는 테스트 컨테이너를 전제로 하며 .env나 개발 DB 자격 증명을 읽지 않는다.

```bash
NOTIFICATION_TEST_JDBC_URL=jdbc:postgresql://127.0.0.1:TEST_PORT/postgres \
  ./gradlew :finder-domain:test --tests 'com.finders.domain.notification.*' \
  :finder-app:test --tests 'com.finders.app.notification.*'
```

운영에서는 내용이나 FID를 출력하지 않고 상태별 작업 개수로 대기/실패를 확인할 수 있다.

```sql
SELECT status, count(*) FROM notification_events GROUP BY status;
SELECT status, count(*) FROM notification_deliveries GROUP BY status;
```

이 테스트는 실제 Firebase 인증·발송과 기기 수신, 운영 migration을 증명하지 않는다.
