package com.finders.external.redis.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate; // Spring Data Redis 라이브러리가 제공
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
@RequiredArgsConstructor
public class RedisService {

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
}