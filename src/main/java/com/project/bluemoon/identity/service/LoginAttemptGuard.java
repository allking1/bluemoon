package com.project.bluemoon.identity.service;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Đếm số lần nhập sai mật khẩu và khóa tạm theo khóa do nơi gọi chọn (ví dụ tài khoản + IP), để người lạ
 * nhập sai không khóa được chủ tài khoản đang đăng nhập từ nơi khác.
 * Lưu trong bộ nhớ: mất khi khởi động lại; chạy nhiều instance thì cần bộ đếm dùng chung.
 */
@Component
public class LoginAttemptGuard {

    static final Duration LOCK_DURATION = Duration.ofMinutes(15);
    private static final Duration EVICTION_INTERVAL = Duration.ofMinutes(1);

    private final Clock clock;
    private final Map<String, Attempts> attemptsByKey = new HashMap<>();
    private Instant lastEviction = Instant.EPOCH;

    public LoginAttemptGuard(Clock clock) {
        this.clock = clock;
    }

    public synchronized boolean isLocked(String key, int maxFailures) {
        Attempts attempts = attemptsByKey.get(key);
        return attempts != null && attempts.failures() >= maxFailures && !isStale(attempts, clock.instant());
    }

    public synchronized void recordFailure(String key) {
        Instant now = clock.instant();
        evictStale(now);
        Attempts previous = attemptsByKey.get(key);
        int failures = previous == null || isStale(previous, now) ? 1 : previous.failures() + 1;
        attemptsByKey.put(key, new Attempts(failures, now));
    }

    public synchronized void clear(String key) {
        attemptsByKey.remove(key);
    }

    public synchronized void clearByPrefix(String prefix) {
        attemptsByKey.keySet().removeIf(key -> key.startsWith(prefix));
    }

    private void evictStale(Instant now) {
        if (lastEviction.plus(EVICTION_INTERVAL).isAfter(now)) {
            return;
        }
        attemptsByKey.values().removeIf(attempts -> isStale(attempts, now));
        lastEviction = now;
    }

    private static boolean isStale(Attempts attempts, Instant now) {
        return !attempts.lastFailureAt().plus(LOCK_DURATION).isAfter(now);
    }

    private record Attempts(int failures, Instant lastFailureAt) {}
}
