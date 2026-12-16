package com.project.bluemoon.chatbot.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ChatInputSanitizerTest {

    private final ChatInputSanitizer sanitizer = new ChatInputSanitizer();

    @Test
    void masksCccdPhoneEmailAndLabeledCmndWhileKeepingMoneyAmounts() {
        String raw = "Toi CCCD 079192000456, CMND: 123456789, SDT 0912345678, email lan.hoang@example.com, phi 125000000 VND";

        String sanitized = sanitizer.sanitize(raw);

        assertFalse(sanitized.contains("079192000456"));
        assertFalse(sanitized.contains("123456789"));
        assertFalse(sanitized.contains("0912345678"));
        assertFalse(sanitized.contains("lan.hoang@example.com"));
        assertTrue(sanitized.contains("[CCCD_ĐÃ_ẨN]"));
        assertTrue(sanitized.contains("[CMND_ĐÃ_ẨN]"));
        assertTrue(sanitized.contains("[SĐT_ĐÃ_ẨN]"));
        assertTrue(sanitized.contains("[EMAIL_ĐÃ_ẨN]"));
        assertTrue(sanitized.contains("125000000 VND"));
    }

    @Test
    void handlesNullOrBlankSafely() {
        assertEquals("", sanitizer.sanitize(null));
        assertEquals("", sanitizer.sanitize("   "));
    }
}
