package com.project.bluemoon.chatbot.service;

import com.project.bluemoon.shared.exception.ConflictException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Giới hạn tần suất theo tài khoản trong bộ nhớ để tránh spam làm cạn quota gói Gemini Free Tier.
 */
@Component
public class ChatbotRateLimiter {

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final Clock clock;
    private final ChatbotProperties properties;
    private final ConcurrentHashMap<Long, Deque<Instant>> requestTimestamps = new ConcurrentHashMap<>();

    public ChatbotRateLimiter(Clock clock, ChatbotProperties properties) {
        this.clock = clock;
        this.properties = properties;
    }

    public void checkAndRecord(long accountId) {
        Instant now = Instant.now(clock);
        Instant cutoff = now.minus(WINDOW);
        int limit = properties.getRateLimitPerMinute();

        Deque<Instant> timestamps = requestTimestamps.computeIfAbsent(accountId, ignored -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
                timestamps.removeFirst();
            }
            if (timestamps.size() >= limit) {
                throw new ConflictException(
                        ChatbotErrors.CHAT_RATE_LIMIT_EXCEEDED,
                        "Chat rate limit exceeded for this account");
            }
            timestamps.addLast(now);
        }
    }
}
