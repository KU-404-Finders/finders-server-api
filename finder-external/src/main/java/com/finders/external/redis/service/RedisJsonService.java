package com.finders.external.redis.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.Optional;
import java.util.List;

@Service
@RequiredArgsConstructor
public class RedisJsonService {

    private final RedisTemplate<String, Object> redisTemplate;
    private final JsonMapper jsonMapper;

    public void setJson(String key, Object value, Duration ttl) {
        try {
            String json = jsonMapper.writeValueAsString(value);
            redisTemplate.opsForValue().set(key, json, ttl);
        } catch (JacksonException e) {
            throw new IllegalStateException("Redis JSON 직렬화에 실패했습니다. key=" + key, e);
        }
    }

    public <T> Optional<T> getJson(String key, Class<T> type) {
        Object raw = redisTemplate.opsForValue().get(key);
        if (raw == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(jsonMapper.readValue(raw.toString(), type));
        } catch (JacksonException e) {
            throw new IllegalStateException("Redis JSON 역직렬화에 실패했습니다. key=" + key, e);
        }
    }

    public boolean setIfAbsent(String key, String value, Duration ttl) {
        Boolean acquired = redisTemplate.opsForValue().setIfAbsent(key, value, ttl);
        return Boolean.TRUE.equals(acquired);
    }

    public void delete(String key) {
        redisTemplate.delete(key);
    }

    /** Execute an atomic state transition using the same string serialization as JSON values. */
    public long executeAtomic(String script, List<String> keys, String... arguments) {
        Long result = redisTemplate.execute(new DefaultRedisScript<>(script, Long.class), keys, (Object[]) arguments);
        if (result == null) {
            throw new IllegalStateException("Redis state transition returned no result");
        }
        return result;
    }
}
