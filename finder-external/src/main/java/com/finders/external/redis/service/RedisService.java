package com.finders.external.redis.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate; // Spring Data Redis 라이브러리가 제공
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

@Service
@RequiredArgsConstructor
public class RedisService {

    private static final DefaultRedisScript<Long> REPLACE_IF_MATCHES = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
            redis.call('SET', KEYS[1], ARGV[2], 'EX', ARGV[3])
            return 1
            """, Long.class);

    private final RedisTemplate<String, Object> redisTemplate;

    /**
     * 데이터를 저장할 때 유효 시간(TTL)을 함께 설정합니다.
     * 인증번호의 경우 5분이 지나면 Redis에서 자동으로 삭제되도록 설계합니다.
     * @param key 저장할 키 (예: 이메일 주소)
     * @param data 저장할 값 (예: 6자리 인증번호)
     * @param duration 유효 시간 (예: Duration.ofMinutes(5))
     */
    public void setValues(String key, String data, Duration duration) {
        redisTemplate.opsForValue().set(key, data, duration);
    }

    /**
     * 키를 통해 저장된 값을 조회합니다.
     * @param key 조회할 키
     * @return 저장된 값 (6자리 난수. 해당 key가 없을 경우 null 반환)
     */
    public String getValues(String key) {
        Object values = redisTemplate.opsForValue().get(key);
        if (values == null) {
            return null;
        }
        return (String) values;
    }

    /**
     * 인증이 완료되거나 명시적으로 데이터를 지워야 할 때 사용합니다.
     * @param key 삭제할 키
     */
    public void deleteValues(String key) {
        redisTemplate.delete(key);
    }

    public boolean setIfAbsent(String key, String data, Duration duration) {
        Boolean result = redisTemplate.opsForValue()
                .setIfAbsent(key, data, duration);

        return Boolean.TRUE.equals(result);
    }

    public String getAndDelete(String key) {
        Object value = redisTemplate.opsForValue().getAndDelete(key);
        return value == null ? null : (String) value;
    }

    public long increment(String key) {
        Long result = redisTemplate.opsForValue().increment(key);
        return result == null ? 0L : result;
    }

    public boolean expire(String key, Duration duration) {
        Boolean result = redisTemplate.expire(key, duration);
        return Boolean.TRUE.equals(result);
    }

    /** 재발급과 비밀번호 재설정이 경합해도 삭제된 Refresh Token을 되살리지 않는다. */
    public boolean replaceIfMatches(String key, String expected, String replacement, Duration ttl) {
        Long result = redisTemplate.execute(REPLACE_IF_MATCHES, List.of(key),
                expected, replacement, Long.toString(ttl.toSeconds()));
        if (result == null) throw new IllegalStateException("Redis 토큰 교체 결과가 없습니다.");
        return result == 1;
    }
}
