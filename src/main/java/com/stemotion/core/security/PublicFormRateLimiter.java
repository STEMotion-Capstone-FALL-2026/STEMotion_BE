package com.stemotion.core.security;

import com.stemotion.core.exception.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * One-hour sliding windows for public forms, bounded and single-instance like {@link AuthRateLimiter}.
 * Forwarding headers are not trusted, so behind a proxy every client shares one key and the limit
 * acts as a site-wide cap. Only {@link #record} counts, so requests that are refused or dropped
 * cannot use up the cap for everyone.
 */
@Component
public class PublicFormRateLimiter {
    static final long WINDOW_MS = 3_600_000;

    @Value("${app.workspace-applications.per-hour:20}")
    private int maxPerHour = 20;
    private final Map<String, ArrayDeque<Long>> windows = new HashMap<>();

    /** Refuses with 429 when this key already used its hour; counts nothing. */
    public synchronized void check(String key) {
        long now = System.currentTimeMillis();
        expire(now);
        if (!windows.containsKey(key) && windows.size() >= 10_000) throw limited();
        var window = windows.get(key);
        if (window != null && window.size() >= maxPerHour) throw limited();
    }

    /** Counts one stored application against this key. */
    public synchronized void record(String key) {
        long now = System.currentTimeMillis();
        expire(now);
        if (!windows.containsKey(key) && windows.size() >= 10_000) return;
        windows.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(now);
    }

    private void expire(long now) {
        long before = now - WINDOW_MS;
        windows.values().forEach(q -> { while (!q.isEmpty() && q.peekFirst() <= before) q.removeFirst(); });
        windows.entrySet().removeIf(e -> e.getValue().isEmpty());
    }

    private static ApiException limited() {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS", "Quá nhiều đơn được gửi. Vui lòng thử lại sau.");
    }
}
