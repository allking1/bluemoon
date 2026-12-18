package com.project.bluemoon.chatbot.service;

import com.project.bluemoon.shared.exception.ConflictException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Giới hạn tần suất theo từng tài khoản và toàn hệ thống trong bộ nhớ để bảo vệ quota gói Gemini Free Tier.
 */
@Component
public class ChatbotRateLimiter {

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final Clock clock;
    private final ChatbotProperties properties;
    private final Map<Long, Deque<Instant>> accountTimestamps = new HashMap<>();
    private final Deque<Instant> globalTimestamps = new ArrayDeque<>();
    private Instant lastCleanupAt;

    public ChatbotRateLimiter(Clock clock, ChatbotProperties properties) {
        this.clock = clock;
        this.properties = properties;
    }

    public void checkAndRecord(long accountId) {
        Instant now = Instant.now(clock);
        Instant cutoff = now.minus(WINDOW);
        int accountLimit = properties.getRateLimitPerMinute();
        int globalLimit = properties.getGlobalRateLimitPerMinute();

        synchronized (globalTimestamps) {
            evictExpired(globalTimestamps, cutoff);
            if (lastCleanupAt == null) {
                lastCleanupAt = now;
            } else if (!now.isBefore(lastCleanupAt.plus(WINDOW))) {
                evictInactiveAccounts(cutoff);
                lastCleanupAt = now;
            }

            if (globalTimestamps.size() >= globalLimit) {
                throw new ConflictException(
                        ChatbotErrors.CHAT_RATE_LIMIT_EXCEEDED,
                        "Global chat rate limit exceeded");
            }

            Deque<Instant> perAccount = accountTimestamps.get(accountId);
            if (perAccount != null) {
                evictExpired(perAccount, cutoff);
                if (perAccount.isEmpty()) {
                    accountTimestamps.remove(accountId);
                    perAccount = null;
                } else if (perAccount.size() >= accountLimit) {
                    throw new ConflictException(
                            ChatbotErrors.CHAT_RATE_LIMIT_EXCEEDED,
                            "Chat rate limit exceeded for this account");
                }
            }

            if (accountLimit <= 0) {
                throw new ConflictException(
                        ChatbotErrors.CHAT_RATE_LIMIT_EXCEEDED,
                        "Chat rate limit exceeded for this account");
            }

            if (perAccount == null) {
                perAccount = new ArrayDeque<>();
                accountTimestamps.put(accountId, perAccount);
            }
            perAccount.addLast(now);
            globalTimestamps.addLast(now);
        }
    }

    int trackedAccountCount() {
        synchronized (globalTimestamps) {
            return accountTimestamps.size();
        }
    }

    private void evictInactiveAccounts(Instant cutoff) {
        accountTimestamps.entrySet().removeIf(entry -> {
            Deque<Instant> timestamps = entry.getValue();
            evictExpired(timestamps, cutoff);
            return timestamps.isEmpty();
        });
    }

    private static void evictExpired(Deque<Instant> timestamps, Instant cutoff) {
        while (!timestamps.isEmpty() && !timestamps.peekFirst().isAfter(cutoff)) {
            timestamps.removeFirst();
        }
    }
}
