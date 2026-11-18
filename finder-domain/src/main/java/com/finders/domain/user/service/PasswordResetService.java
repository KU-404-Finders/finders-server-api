package com.finders.domain.user.service;

import com.finders.common.dto.*;
import com.finders.common.exception.PasswordResetUnavailableException;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import com.finders.external.email.service.EmailService;
import com.finders.external.redis.service.PasswordResetSecrets;
import com.finders.external.redis.service.PasswordResetStore;
import com.finders.external.redis.service.RedisService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;

@Service
public class PasswordResetService {
    public static final Duration CODE_TTL = Duration.ofMinutes(5);
    public static final Duration TOKEN_TTL = Duration.ofMinutes(10);
    private static final String INVALID_CODE = "인증번호가 일치하지 않거나 만료되었습니다. 새 인증번호를 요청해 주세요.";
    private static final String INVALID_TOKEN = "비밀번호 재설정 요청이 만료되었거나 이미 사용되었습니다. 처음부터 다시 진행해 주세요.";

    private final UserRepository users;
    private final PasswordResetStore store;
    private final RedisService redis;
    private final EmailService email;
    private final PasswordEncoder passwords;
    private final ApplicationEventPublisher events;
    private final String dummyCodeHash;

    public PasswordResetService(UserRepository users, PasswordResetStore store, RedisService redis,
                                EmailService email, PasswordEncoder passwords, ApplicationEventPublisher events) {
        this.users = users;
        this.store = store;
        this.redis = redis;
        this.email = email;
        this.passwords = passwords;
        this.events = events;
        this.dummyCodeHash = passwords.encode("000000");
    }

    public void requestReset(PasswordResetRequest request, String clientIp) {
        String selector = PasswordResetSecrets.fingerprint(request.email());
        store.checkLimit("REQUEST:IP:" + PasswordResetSecrets.fingerprint(clientIp), 20, Duration.ofHours(1));
        store.checkLimit("COOLDOWN:" + selector, 1, Duration.ofSeconds(60));
        store.checkLimit("REQUEST:EMAIL:" + selector, 5, Duration.ofHours(1));
        String generation = PasswordResetSecrets.randomToken();
        // 새 요청 접수 즉시 이전 인증번호와 resetToken을 모두 무효화한다.
        store.start(selector, generation, CODE_TTL);
        try {
            // 사용자 조회와 SMTP를 요청 스레드에서 분리해 가입 여부에 따른 응답 차이를 줄인다.
            events.publishEvent(new PasswordResetRequested(request.email(), generation));
        } catch (TaskRejectedException exception) {
            store.cancel(selector, generation);
            throw new PasswordResetUnavailableException();
        }
    }

    /** 메일 전용 Executor에서 호출한다. 오래 대기한 이전 작업은 최신 상태를 덮어쓰지 못한다. */
    public void deliverCode(PasswordResetRequested request) {
        String selector = PasswordResetSecrets.fingerprint(request.email());
        try {
            var account = users.findByEmail(request.email());
            if (account.isEmpty()) {
                store.cancel(selector, request.generation());
                return;
            }
            String code = email.generateAuthCode();
            // 재설정 인증도 회원 ID에 묶어 같은 이메일의 새 계정에 재사용되지 않게 한다.
            if (store.issueCode(selector, request.generation(), account.get().getId() + ":" + request.email(), passwords.encode(code), CODE_TTL)) {
                email.sendPasswordResetCode(request.email(), code);
            }
        } catch (RuntimeException exception) {
            store.cancel(selector, request.generation());
            throw new PasswordResetUnavailableException();
        }
    }

    public PasswordResetVerifyResponse verifyCode(PasswordResetVerifyRequest request, String clientIp) {
        String selector = PasswordResetSecrets.fingerprint(request.email());
        store.checkLimit("VERIFY:IP:" + PasswordResetSecrets.fingerprint(clientIp), 60, Duration.ofMinutes(10));
        store.checkLimit("VERIFY:EMAIL:" + selector, 10, Duration.ofMinutes(10));
        String savedHash = store.codeHash(selector);
        // 없는 계정/코드도 같은 BCrypt 비교 비용을 부담한다.
        boolean matches = passwords.matches(request.authCode(), savedHash == null ? dummyCodeHash : savedHash);
        if (savedHash == null) throw new IllegalArgumentException(INVALID_CODE);
        String token = selector + "." + PasswordResetSecrets.randomToken();
        if (!store.verifyAndIssueToken(selector, savedHash, matches,
                PasswordResetSecrets.fingerprint(token), TOKEN_TTL)) {
            throw new IllegalArgumentException(INVALID_CODE);
        }
        return new PasswordResetVerifyResponse(token, TOKEN_TTL.toSeconds());
    }

    @Transactional
    public void confirmReset(PasswordResetConfirmRequest request, String clientIp) {
        store.checkLimit("CONFIRM:IP:" + PasswordResetSecrets.fingerprint(clientIp), 30, Duration.ofMinutes(10));
        if (!request.newPassword().equals(request.newPasswordConfirm())) {
            throw new IllegalArgumentException("새 비밀번호와 비밀번호 확인이 일치하지 않습니다.");
        }
        String token = request.resetToken();
        if (token == null || !token.matches("^[a-f0-9]{64}\\.[A-Za-z0-9_-]{43}$")) {
            throw new IllegalArgumentException(INVALID_TOKEN);
        }
        String identity = store.consumeToken(token.substring(0, 64), PasswordResetSecrets.fingerprint(token));
        if (identity == null || !identity.matches("^[0-9]+:.+$")) throw new IllegalArgumentException(INVALID_TOKEN);
        String userEmail = identity.substring(identity.indexOf(':') + 1);
        Long userId = Long.valueOf(identity.substring(0, identity.indexOf(':')));
        User user = users.findByIdForModeration(userId)
                .filter(u -> u.getEmail().equals(userEmail))
                .orElseThrow(() -> new IllegalArgumentException(INVALID_TOKEN));
        user.changePassword(passwords.encode(request.newPassword()));
        // DB 실패 시 토큰을 복구하지 않는다. 새 요청을 시작해야 한다(재사용 방지 우선).
        try {
            redis.deleteValues("RT:USER:" + user.getId());
        } catch (RuntimeException exception) {
            throw new PasswordResetUnavailableException();
        }
        events.publishEvent(new PasswordResetCompleted(userEmail));
    }
}
