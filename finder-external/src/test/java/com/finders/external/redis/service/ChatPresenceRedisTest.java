package com.finders.external.redis.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "NOTIFICATION_TEST_REDIS_PORT", matches = "[0-9]+")
class ChatPresenceRedisTest {
    @Test void independentSessionsSharePresenceAndExpiredLeaseDoesNotSuppressPush() {
        var factory = new LettuceConnectionFactory("127.0.0.1",
                Integer.parseInt(System.getenv("NOTIFICATION_TEST_REDIS_PORT")));
        factory.afterPropertiesSet();
        var redis = new StringRedisTemplate(factory);
        String key = "finders:chat:presence:701:801";
        try {
            var a = new ChatPresence(factory, true);
            var b = new ChatPresence(factory, true);
            a.renew(701L, 801L, "session-a");
            assertThat(b.watching(701L, 801L)).isTrue();
            assertThat(b.watching(701L, 802L)).isFalse();
            assertThat(redis.getExpire(key)).isBetween(1L, 30L);

            b.renew(701L, 801L, "session-b");
            a.remove(701L, 801L, "session-a");
            assertThat(a.watching(701L, 801L)).isTrue();
            redis.opsForZSet().add(key, "session-b", 1);
            assertThat(a.watching(701L, 801L)).isFalse();
            assertThat(new ChatPresence(factory, false).watching(701L, 801L)).isFalse();
        } finally {
            try { redis.delete(key); }
            finally { factory.destroy(); }
        }
    }
}
