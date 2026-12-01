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
 * Giới hạn tần suất theo từng tài khoản và toàn hệ thống trong bộ nhớ để bảo vệ quota gói Gemini Free Tier.
 */
@Component
public class ChatbotRateLimiter {

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final Clock clock;
    private final ChatbotProperties properties;
    private final ConcurrentHashMap<Long, Deque<Instant>> accountTimestamps = new ConcurrentHashMap<>();
    private final Deque<Instant> globalTimestamps = new ArrayDeque<>();

    public ChatbotRateLimiter(Clock clock, ChatbotProperties properties) {
        this.clock = clock;
        this.properties = properties;
    }

    public void checkAndRecord(long accountId) {
        Instant now = Instant.now(clock);
        Instant cutoff = now.minus(WINDOW);
        int accountLimit = properties.getRateLimitPerMinute();
        int globalLimit = properties.getGlobalRateLimitPerMinute();

        Deque<Instant> perAccount = accountTimestamps.computeIfAbsent(accountId, ignored -> new ArrayDeque<>());
        synchronized (globalTimestamps) {
            evictExpired(globalTimestamps, cutoff);
            if (globalTimestamps.size() >= globalLimit) {
                throw new ConflictException(
                        ChatbotErrors.CHAT_RATE_LIMIT_EXCEEDED,
                        "Global chat rate limit exceeded");
            }
            synchronized (perAccount) {
                evictExpired(perAccount, cutoff);
                if (perAccount.size() >= accountLimit) {
                    throw new ConflictException(
                            ChatbotErrors.CHAT_RATE_LIMIT_EXCEEDED,
                            "Chat rate limit exceeded for this account");
                }
                perAccount.addLast(now);
                globalTimestamps.addLast(now);
            }
        }
    }

    private static void evictExpired(Deque<Instant> timestamps, Instant cutoff) {
        while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
            timestamps.removeFirst();
        }
    }
}
