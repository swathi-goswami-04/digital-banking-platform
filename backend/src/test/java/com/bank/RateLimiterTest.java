package com.bank;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.Duration;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RateLimiterTest {
    @SuppressWarnings("unchecked")
    @Test void blocksOnceLimitExceededAndSetsTtlOnFirstHit() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.increment("rl:t:u")).thenReturn(1L, 2L, 3L);
        RateLimiter rl = new RateLimiter(redis);
        rl.check("t", "u", 2, Duration.ofMinutes(1));
        rl.check("t", "u", 2, Duration.ofMinutes(1));
        var ex = assertThrows(ResponseStatusException.class, () -> rl.check("t", "u", 2, Duration.ofMinutes(1)));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatusCode());
        verify(redis, times(1)).expire("rl:t:u", Duration.ofMinutes(1));
    }

    @SuppressWarnings("unchecked")
    @Test void failsOpenWhenRedisIsDown() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new RuntimeException("redis down"));
        assertDoesNotThrow(() -> new RateLimiter(redis).check("t", "u", 1, Duration.ofMinutes(1)));
    }
}
