package com.project.bluemoon.chatbot.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.project.bluemoon.shared.exception.ConflictException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class ChatbotRateLimiterTest {

    @Test
    void blocksWhenPerMinuteLimitExceededAndResetsAfterOneMinute() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-30T10:00:00Z"));
        ChatbotProperties properties = new ChatbotProperties();
        properties.setRateLimitPerMinute(2);

        ChatbotRateLimiter limiter = new ChatbotRateLimiter(clock, properties);

        assertDoesNotThrow(() -> limiter.checkAndRecord(10L));
        assertDoesNotThrow(() -> limiter.checkAndRecord(10L));

        ConflictException ex = assertThrows(ConflictException.class, () -> limiter.checkAndRecord(10L));
        assertEquals(ChatbotErrors.CHAT_RATE_LIMIT_EXCEEDED, ex.getCode());

        // Different account is tracked independently
        assertDoesNotThrow(() -> limiter.checkAndRecord(20L));

        // After 61 seconds the sliding window opens again
        clock.advanceSeconds(61);
        assertDoesNotThrow(() -> limiter.checkAndRecord(10L));
    }

    @Test
    void blocksWhenGlobalPerMinuteLimitExceededAcrossDifferentAccounts() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-30T10:00:00Z"));
        ChatbotProperties properties = new ChatbotProperties();
        properties.setRateLimitPerMinute(6);
        properties.setGlobalRateLimitPerMinute(3);

        ChatbotRateLimiter limiter = new ChatbotRateLimiter(clock, properties);

        assertDoesNotThrow(() -> limiter.checkAndRecord(1L));
        assertDoesNotThrow(() -> limiter.checkAndRecord(2L));
        assertDoesNotThrow(() -> limiter.checkAndRecord(3L));

        ConflictException ex = assertThrows(ConflictException.class, () -> limiter.checkAndRecord(4L));
        assertEquals(ChatbotErrors.CHAT_RATE_LIMIT_EXCEEDED, ex.getCode());
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        private MutableClock(Instant initial) {
            this.current = initial;
        }

        private void advanceSeconds(long seconds) {
            this.current = this.current.plusSeconds(seconds);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
