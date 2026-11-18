# 회원 탈퇴와 동일 이메일 재가입

## 처리 정책

- 본인 인증이 완료된 계정은 이용 정지, 게시글의 SEARCHING/RETURNED 상태, 진행 중인 채팅에 관계없이 탈퇴할 수 있다.
- 기존 `users` 행을 삭제한다. 같은 이메일로 이메일 인증 후 재가입하면 새 ID를 발급하며 계정 복구나 이전 데이터 연결을 하지 않는다.
- 작성한 분실·습득 게시글과 댓글을 삭제한다. 삭제되는 게시글의 다른 회원 댓글 및 실내·실외 위치도 삭제한다.
- 푸시 기기, 차단 관계를 삭제한다. 알림·개인 설정은 기존 DB 외래 키의 ON DELETE CASCADE로 정리한다.
- 채팅방·메시지와 신고 기록은 기존 스칼라 회원 ID로 보존하며, 기존 화면/API는 탈퇴한 사용자로 표시한다. 새 ID는 이전 채팅에 접근할 수 없다.
- 이미지와 Redis 매칭 작업·결과, refresh token 정리는 탈퇴와 동일한 DB 트랜잭션에서 `withdrawal_cleanup`에 기록한다. 워커가 커밋된 작업을 10초마다 최대 50개 처리하며 실패 시 60초 뒤 재시도한다.
- 이미지 삭제와 Redis 접근은 탈퇴 요청에서 실행하지 않는다. feature 프로필의 게시글 삭제 트리거가 검색 문서·이미지 벡터도 같은 트랜잭션에서 삭제한다. 타 계정의 매칭 응답은 기존 후보 필터로 삭제 게시글을 제외하고, 정리 워커가 반대 유형 매칭을 재계산한다.
- DB 장애 등의 기술적 실패는 성공으로 응답하지 않는다. DB 삭제 실패 시 데이터와 정리 작업 모두 롤백한다.

## 정지 계정의 로그인과 탈퇴

`POST /api/v1/auth/login`은 이메일·비밀번호 확인 후 정지 계정에 다음 응답을 반환한다. **HTTP 403이며 일반 로그인 성공이 아니다.**

```json
{
  "success": false,
  "message": "이용이 정지된 계정입니다.",
  "data": {
    "userId": 10,
    "admin": false,
    "suspended": true,
    "withdrawalToken": "<5분짜리 JWT>"
  }
}
```

Access/Refresh Token은 발급하거나 Redis에 저장하지 않는다. 앱은 정지 안내 → 탈퇴 확인 → 완료 팝업을 표시한다. 임시 토큰은 메모리에만 보관하며 로그인 토큰 저장소에 넣거나 로그로 출력하지 않는다. 취소·완료·실패 시 폐기하며 실패 후에는 다시 로그인하여 본인 확인한다.

기존 `DELETE /api/v1/auth/withdraw`에 `Authorization: Bearer <withdrawalToken>`을 전달한다. 해당 토큰은 이 메서드·경로에서만 인증된다. 정상 Access Token으로도 탈퇴할 수 있고, 발급 후 이용 정지된 Access Token도 이 경로에서만 허용한다. Refresh Token은 탈퇴에 사용할 수 없다.

## 토큰과 재가입 격리

- 모든 JWT에 `user_id`를 넣고 HTTP 인증·refresh 재발급·STOMP 연결과 기존 세션 사용 시 현재 회원 ID와 비교한다.
- 이메일 subject와 기존 Authentication 이름은 유지하여 컨트롤러의 이메일 계약을 보존한다.
- Refresh Token 키는 `RT:USER:<userId>`를 사용한다. 지연된 탈퇴 정리가 같은 이메일의 새 계정 토큰을 삭제하지 않는다.
- 비밀번호 재설정 인증 정보도 `userId:email`에 묶어 이전 계정의 코드·resetToken이 새 계정에 사용되지 않게 한다.

## 배포와 검증

- **회원 ID가 없는 기존 JWT는 거부한다. 배포 후 기존 사용자는 다시 로그인해야 한다.** 기존 비밀번호 재설정 요청도 새로 시작해야 한다. 예전 이메일 기반 Redis RT 키는 더 이상 읽지 않고 기존 TTL로 만료된다.
- 현재 기본/운영 `ddl-auto=update`가 새 `WithdrawalCleanup` 엔티티의 테이블과 인덱스를 생성한다. `validate`/`none` 환경은 배포 전에 동일 스키마를 별도로 적용해야 한다.
- 기존 알림 마이그레이션의 users 참조 CASCADE와 feature 프로필 삭제 트리거를 유지한다. 운영 DB 스키마가 소스와 동일한지는 배포 환경에서 확인해야 한다.
- 정지 로그인 403 응답을 처리하는 Android와 iOS 클라이언트의 배포를 서버와 조율한다. iOS 클라이언트는 워크스페이스의 `front/finders-ios`에서 관리한다.
- 서버 `./gradlew test`, Android `./gradlew :app:testDebugUnitTest :app:assembleDebug`로 검증한다. 실제 기기에서 정지 안내·확인·완료, 실패 후 재로그인, 같은 이메일 재가입을 확인한다.
- PostgreSQL 알림 CASCADE 및 pgvector 트리거 검증은 별도 테스트 DB 환경변수가 필요한 기존 통합 테스트를 사용한다. H2 테스트 통과만으로 운영 스키마를 검증했다고 간주하지 않는다.
