package com.bank;

import org.slf4j.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import java.time.Duration;

/** Fixed-window counter in Redis. Fails open (logs) if Redis is down so payments stay available. */
@Component
class RateLimiter {
    static final Logger log = LoggerFactory.getLogger(RateLimiter.class);
    final StringRedisTemplate redis;
    RateLimiter(StringRedisTemplate redis) { this.redis = redis; }

    void check(String bucket, String id, int max, Duration window) {
        Long n;
        try {
            String k = "rl:" + bucket + ":" + id;
            n = redis.opsForValue().increment(k);
            if (n != null) {
                Long ttl = n > max ? redis.getExpire(k) : null;     // self-heal a key that lost its TTL
                if (n == 1 || (ttl != null && ttl < 0)) redis.expire(k, window);
            }
        } catch (RuntimeException e) { log.warn("rate limiter unavailable, allowing request: {}", e.getMessage()); return; }
        if (n != null && n > max) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many requests, please slow down");
    }
}
