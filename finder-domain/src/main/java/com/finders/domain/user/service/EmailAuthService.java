package com.finders.domain.user.service;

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
        redisService.setValues(email, authCode, Duration.ofMinutes(5));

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

    /**
     * 사용자가 입력한 코드와 Redis에 저장된 코드를 비교
     */
    public boolean verifyCode(String email, String code) {
        String savedCode = redisService.getValues(email);

        // 코드가 일치하면 성공 후 Redis에서 삭제 (1회성 인증)
        if (code.equals(savedCode)) {
            redisService.deleteValues(email);
            return true;
        }
        return false;
        /**
         * todo:
         * 현재는 TTL(5분)이 지나기 전까진 틀려도 무한히 인증코드 시도가 가능합니다.
         * 추후 보안을 위해 최대 시도 횟수 제한을 둬서 개선 가능합니다.
         */
    }
}