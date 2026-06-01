package com.finders.domain.user.service;

import com.finders.common.exception.RedisOperationException;
import com.finders.external.email.service.EmailService;
import com.finders.external.redis.service.RedisService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
@RequiredArgsConstructor
public class EmailAuthService {

    private final EmailService emailService;
    private final RedisService redisService;

    /**
     * 인증번호 발송과 저장을 Atomic하게 실행
     */
    public void sendVerificationCode(String email) {
        // 1. 6자리 인증 코드 생성
        String authCode = emailService.generateAuthCode();

        // 2. Redis에 저장 (Key: 이메일, Value: 인증코드, TTL: 5분)
        // 나중에 사용자가 코드를 입력했을 때 이메일을 키로 조회하기 위해
        try {
            redisService.setValues(email, authCode, Duration.ofMinutes(5));
        } catch (RuntimeException e) {
            throw new RedisOperationException(
                    "이메일 인증코드 저장 실패 [단계: REDIS_SET] [key(email): " + email + "] " +
                            "[ttlMinutes: 5] " +
                            "[원인타입: " + e.getClass().getSimpleName() + "] " +
                            "[원인메시지: " + safeMessage(e) + "]",
                    e
            );
        }

        // 3. 실제 이메일 발송
        emailService.sendEmail(email, authCode);

        /**
         * todo:
         * 현재 sendVerificationCode 메소드는 이메일이 실제로 발송될 때까지 사용자의 요청을 붙잡아둡니다(동기 방식).
         * 만약 메일 서버 응답이 느려지면 사용자는 앱이 멈춘 것처럼 느낄 수 있습니다.
         * 추후 고도화 단계에서는 @Async 어노테이션이나 메시지 큐(Kafka)를 도입하여,
         * "인증번호 발송을 접수했습니다"라고 즉시 응답을 주고 메일은 백그라운드에서 보내는 방식으로 개선할 수 있습니다.
         * 지금은 초기 단계이므로 직관적인 동기 방식으로 먼저 구현합니다.
         */
    }

    private String safeMessage(Throwable throwable) {
        return throwable.getMessage() == null || throwable.getMessage().isBlank()
                ? "메시지 없음"
                : throwable.getMessage();
    }
}