package com.budsbaz.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.budsbaz.platform.ApiException;

/**
 * In-memory sliding-window limiter. Enough for one server; moves to Redis when there are two
 * (see docs/BACKLOG.md).
 */
@Component
class RateLimiter {

    private final Clock clock;
    private final ConcurrentHashMap<String, Deque<Instant>> hits = new ConcurrentHashMap<>();

    RateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** Records one hit for the key, or throws {@code rate_limited} if the key is over its limit. */
    void hit(String key, int limit, Duration window) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(window);
        Deque<Instant> timestamps = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= limit) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate_limited",
                        "Too many attempts. Please try again later.");
            }
            timestamps.addLast(now);
        }
    }
}
