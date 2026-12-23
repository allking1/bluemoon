package com.project.bluemoon.identity.service;

import com.project.bluemoon.shared.exception.ConflictException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Giới hạn tần suất đăng nhập / đăng ký trong bộ nhớ theo cửa sổ trượt 1 phút.
 * Có tự động dọn khóa hết hạn để tránh rò rỉ bộ nhớ.
 * Khi triển khai nhiều instance, nên chuyển sang bộ đếm phân tán (ví dụ Redis).
 */
@Component
public class AuthRateLimiter {

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final Clock clock;
    private final boolean enabled;
    private final int loginPerUsernameLimit;
    private final int loginPerIpLimit;
    private final int registerPerIpLimit;

    private final Map<String, Deque<Instant>> buckets = new HashMap<>();
    private Instant lastEviction = Instant.EPOCH;

    public AuthRateLimiter(Clock clock) {
        this(clock, true, 30, 60, 15);
    }

    @Autowired
    public AuthRateLimiter(
            Clock clock,
            @Value("${bluemoon.auth.rate-limit.enabled:true}") boolean enabled,
            @Value("${bluemoon.auth.rate-limit.login-per-username-per-minute:30}") int loginPerUsernameLimit,
            @Value("${bluemoon.auth.rate-limit.login-per-ip-per-minute:60}") int loginPerIpLimit,
            @Value("${bluemoon.auth.rate-limit.register-per-ip-per-minute:15}") int registerPerIpLimit) {
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.enabled = enabled;
        this.loginPerUsernameLimit = Math.max(1, loginPerUsernameLimit);
        this.loginPerIpLimit = Math.max(1, loginPerIpLimit);
        this.registerPerIpLimit = Math.max(1, registerPerIpLimit);
    }

    public void checkLogin(String clientIp, String username) {
        if (!enabled) {
            return;
        }
        String ipKey = "login:ip:" + normalizeKey(clientIp);
        // Kèm IP để một người lạ không làm hết lượt đăng nhập của chủ tài khoản ở nơi khác.
        String userKey = "login:user:" + normalizeKey(username).toLowerCase() + "|" + normalizeKey(clientIp);
        Instant now = Instant.now(clock);
        synchronized (buckets) {
            evictIfNeeded(now);
            ensureWithinLimit(ipKey, loginPerIpLimit, now);
            ensureWithinLimit(userKey, loginPerUsernameLimit, now);
            record(ipKey, now);
            record(userKey, now);
        }
    }

    public void checkRegister(String clientIp) {
        if (!enabled) {
            return;
        }
        String ipKey = "register:ip:" + normalizeKey(clientIp);
        Instant now = Instant.now(clock);
        synchronized (buckets) {
            evictIfNeeded(now);
            ensureWithinLimit(ipKey, registerPerIpLimit, now);
            record(ipKey, now);
        }
    }

    private void ensureWithinLimit(String key, int limit, Instant now) {
        Deque<Instant> timestamps = buckets.get(key);
        if (timestamps == null) {
            return;
        }
        prune(timestamps, now.minus(WINDOW));
        if (timestamps.size() >= limit) {
            throw new ConflictException(
                    "AUTH_RATE_LIMIT_EXCEEDED",
                    "Too many authentication attempts. Please wait a minute and try again.");
        }
    }

    private void record(String key, Instant now) {
        buckets.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(now);
    }

    private void evictIfNeeded(Instant now) {
        if (lastEviction.plus(WINDOW).isAfter(now)) {
            return;
        }
        Instant cutoff = now.minus(WINDOW);
        buckets.entrySet().removeIf(entry -> {
            prune(entry.getValue(), cutoff);
            return entry.getValue().isEmpty();
        });
        lastEviction = now;
    }

    private static void prune(Deque<Instant> queue, Instant cutoff) {
        while (!queue.isEmpty() && queue.peekFirst().isBefore(cutoff)) {
            queue.removeFirst();
        }
    }

    private static String normalizeKey(String value) {
        return (value == null || value.isBlank()) ? "unknown" : value.trim();
    }
}
