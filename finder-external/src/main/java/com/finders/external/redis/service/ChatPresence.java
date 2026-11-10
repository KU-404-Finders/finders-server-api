package com.finders.external.redis.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
public class ChatPresence {
    private static final DefaultRedisScript<Long> RENEW = new DefaultRedisScript<>("""
            local t = redis.call('TIME')
            local now = t[1] * 1000 + math.floor(t[2] / 1000)
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now)
            redis.call('ZADD', KEYS[1], now + 30000, ARGV[1])
            redis.call('PEXPIRE', KEYS[1], 30000)
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> WATCHING = new DefaultRedisScript<>("""
            local t = redis.call('TIME')
            local now = t[1] * 1000 + math.floor(t[2] / 1000)
            return redis.call('ZCOUNT', KEYS[1], '(' .. now, '+inf')
            """, Long.class);

    private final StringRedisTemplate redis;
    private final boolean enabled;

    public ChatPresence(RedisConnectionFactory factory, @Value("${notifications.enabled:false}") boolean enabled) {
        this.redis = new StringRedisTemplate(factory);
        this.enabled = enabled;
    }

    public void renew(long userId, long roomId, String subscription) {
        if (!enabled) return;
        try {
            redis.execute(RENEW, List.of(key(userId, roomId)), subscription);
        } catch (DataAccessException failure) {
            log.debug("채팅 구독 임대 갱신 실패");
        }
    }

    public void remove(long userId, long roomId, String subscription) {
        if (!enabled) return;
        try {
            redis.opsForZSet().remove(key(userId, roomId), subscription);
        } catch (DataAccessException failure) {
            log.debug("채팅 구독 임대 해제 실패");
        }
    }

    public boolean watching(long userId, long roomId) {
        if (!enabled) return false;
        try {
            Long count = redis.execute(WATCHING, List.of(key(userId, roomId)));
            return count != null && count > 0;
        } catch (DataAccessException failure) {
            // Presence is advisory. Prefer delivery if Redis is unavailable.
            log.debug("채팅 구독 확인 실패");
            return false;
        }
    }

    private String key(long userId, long roomId) {
        return "finders:chat:presence:" + userId + ":" + roomId;
    }
}
