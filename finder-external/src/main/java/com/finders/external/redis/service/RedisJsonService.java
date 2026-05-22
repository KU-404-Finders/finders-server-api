package com.finders.external.redis.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;

/**
 * Redis에 Java 객체를 JSON 문자열로 넣고/꺼내는 공통 유틸.
 *
 * MatchJobStore(RedisMatchJobStore)가 MatchJobSnapshot을 저장할 때 사용.
 * 기존 RedisService는 String만 다루므로, 객체 저장용으로 분리함.
 */
@Service
@RequiredArgsConstructor
public class RedisJsonService {

    private final RedisTemplate<String, Object> redisTemplate;
    private final ObjectMapper objectMapper;

    /** 객체 → JSON 문자열 → Redis SET (TTL 있으면 만료) */
    public void setJson(String key, Object value, Duration ttl) {
        try {
            String json = objectMapper.writeValueAsString(value);
            redisTemplate.opsForValue().set(key, json, ttl);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Redis JSON 직렬화에 실패했습니다. key=" + key, e);
        }
    }

    /** Redis GET → JSON 문자열 → Java 객체 */
    public <T> Optional<T> getJson(String key, Class<T> type) {
        Object raw = redisTemplate.opsForValue().get(key);
        if (raw == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(raw.toString(), type));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Redis JSON 역직렬화에 실패했습니다. key=" + key, e);
        }
    }

    /**
     * 키가 없을 때만 값 설정 (SET if Not eXists).
     * 워커 락: "이 스레드만 이 ID 계산 담당" 표시할 때 사용.
     */
    public boolean setIfAbsent(String key, String value, Duration ttl) {
        Boolean acquired = redisTemplate.opsForValue().setIfAbsent(key, value, ttl);
        return Boolean.TRUE.equals(acquired);
    }

    public void delete(String key) {
        redisTemplate.delete(key);
    }
}
