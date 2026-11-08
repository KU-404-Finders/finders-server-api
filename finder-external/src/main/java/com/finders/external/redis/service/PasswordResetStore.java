package com.finders.external.redis.service;

import com.finders.common.exception.PasswordResetRateLimitException;
import com.finders.common.exception.PasswordResetUnavailableException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

/**
 * 이메일별 한 개의 상태에서 인증번호 → 재설정 토큰 → 소비 순서로 전이한다.
 * 비교·시도 횟수 증가·토큰 발급/소비를 Lua로 묶어 동시 요청의 중복 성공을 막는다.
 */
@Service
public class PasswordResetStore {
    private static final DefaultRedisScript<Long> LIMIT = new DefaultRedisScript<>("""
            local count = tonumber(redis.call('GET', KEYS[1]) or '0')
            if count >= tonumber(ARGV[1]) then
                return math.max(1, redis.call('TTL', KEYS[1]))
            end
            count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('EXPIRE', KEYS[1], ARGV[2]) end
            return 0
            """, Long.class);
    private static final DefaultRedisScript<Long> START = new DefaultRedisScript<>("""
            redis.call('DEL', KEYS[1])
            redis.call('HSET', KEYS[1], 'generation', ARGV[1], 'attempts', '0')
            redis.call('EXPIRE', KEYS[1], ARGV[2])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> ISSUE_CODE = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'generation') ~= ARGV[1] then return 0 end
            redis.call('HSET', KEYS[1], 'email', ARGV[2], 'codeHash', ARGV[3])
            redis.call('EXPIRE', KEYS[1], ARGV[4])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> VERIFY = new DefaultRedisScript<>("""
            local code = redis.call('HGET', KEYS[1], 'codeHash')
            if not code or code ~= ARGV[1] then return 0 end
            local attempts = redis.call('HINCRBY', KEYS[1], 'attempts', 1)
            if attempts > 5 then return 0 end
            if ARGV[2] ~= '1' then
                if attempts == 5 then redis.call('HDEL', KEYS[1], 'codeHash') end
                return 0
            end
            redis.call('HDEL', KEYS[1], 'codeHash')
            redis.call('HSET', KEYS[1], 'tokenHash', ARGV[3])
            redis.call('EXPIRE', KEYS[1], ARGV[4])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<String> CONSUME = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'tokenHash') ~= ARGV[1] then return '' end
            local email = redis.call('HGET', KEYS[1], 'email') or ''
            redis.call('DEL', KEYS[1])
            return email
            """, String.class);
    private static final DefaultRedisScript<Long> CANCEL = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'generation') ~= ARGV[1] then return 0 end
            return redis.call('DEL', KEYS[1])
            """, Long.class);

    private final StringRedisTemplate redis;

    public PasswordResetStore(RedisConnectionFactory connectionFactory) {
        // 기존 RedisTemplate의 hash serializer에 의존하지 않고 모든 상태를 문자열로 저장한다.
        this.redis = new StringRedisTemplate(connectionFactory);
    }

    public void checkLimit(String bucket, int maximum, Duration window) {
        long retryAfter = execute(LIMIT, "PWD_RESET:LIMIT:" + bucket,
                Integer.toString(maximum), Long.toString(window.toSeconds()));
        if (retryAfter > 0) throw new PasswordResetRateLimitException(retryAfter);
    }

    public void start(String selector, String generation, Duration ttl) {
        execute(START, stateKey(selector), generation, Long.toString(ttl.toSeconds()));
    }

    public boolean issueCode(String selector, String generation, String email, String codeHash, Duration ttl) {
        return execute(ISSUE_CODE, stateKey(selector), generation, email, codeHash,
                Long.toString(ttl.toSeconds())) == 1;
    }

    public String codeHash(String selector) {
        return safely(() -> (String) redis.opsForHash().get(stateKey(selector), "codeHash"));
    }

    public boolean verifyAndIssueToken(String selector, String expectedHash, boolean matches,
                                      String tokenHash, Duration ttl) {
        return execute(VERIFY, stateKey(selector), expectedHash, matches ? "1" : "0", tokenHash,
                Long.toString(ttl.toSeconds())) == 1;
    }

    public String consumeToken(String selector, String tokenHash) {
        return safely(() -> {
            String email = redis.execute(CONSUME, List.of(stateKey(selector)), tokenHash);
            if (email == null) throw new PasswordResetUnavailableException();
            return email.isEmpty() ? null : email;
        });
    }

    public void cancel(String selector, String generation) {
        execute(CANCEL, stateKey(selector), generation);
    }

    private long execute(DefaultRedisScript<Long> script, String key, String... arguments) {
        return safely(() -> {
            Long result = redis.execute(script, List.of(key), (Object[]) arguments);
            if (result == null) throw new PasswordResetUnavailableException();
            return result;
        });
    }

    private <T> T safely(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (RuntimeException exception) {
            // Redis 예외에 키·인증 데이터가 포함될 수 있으므로 외부 응답/로그에 전달하지 않는다.
            throw new PasswordResetUnavailableException();
        }
    }

    private String stateKey(String selector) {
        return "PWD_RESET:STATE:" + selector;
    }
}
