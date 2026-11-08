package com.finders.external.redis.service;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
class RedisJsonServiceTest {
    private final RedisTemplate<String, Object> redis = mock(RedisTemplate.class);
    private final RedisJsonService service = new RedisJsonService(redis, JsonMapper.builder().build());

    @Test
    void missingScriptResultIsAnErrorSoRefreshCannotBeAcknowledged() {
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(null);
        assertThatThrownBy(() -> service.executeAtomic("return 0", List.of("test:job"), "argument"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Redis state transition returned no result");
    }

    @Test
    void zeroResultRemainsAValidAcknowledgedTransition() {
        when(redis.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(0L);
        assertThat(service.executeAtomic("return 0", List.of("test:job"), "argument")).isZero();
    }
}
