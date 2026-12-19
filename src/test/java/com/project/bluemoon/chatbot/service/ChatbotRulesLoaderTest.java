package com.project.bluemoon.chatbot.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

class ChatbotRulesLoaderTest {

    @Test
    void loadsBusinessRulesMarkdownFromClasspath() {
        ChatbotProperties properties = new ChatbotProperties();
        ChatbotRulesLoader loader = new ChatbotRulesLoader(new DefaultResourceLoader(), properties);

        String instruction = loader.loadSystemInstruction();

        assertTrue(instruction.contains("BlueMoon"));
        assertTrue(instruction.contains("BUILDING_TENANT"));
        assertTrue(instruction.contains("[validFrom, validTo)"));
        assertTrue(instruction.contains("AREA_RATE"));
        assertTrue(instruction.contains("Idempotency-Key"));
        assertTrue(instruction.contains("DRAFT → OPEN → CLOSED"));
        assertTrue(instruction.contains("In-App"));
        assertTrue(instruction.contains("under 100 Vietnamese space-separated words"));
        assertTrue(instruction.contains("OUTPUT REMINDER (STRICT)"));
        assertTrue(instruction.contains("300-400"));
        assertTrue(instruction.contains("Luật Nhà ở"));
        assertTrue(instruction.contains("Luật Đất đai"));
        assertTrue(instruction.contains("BM-xxx"));
        assertTrue(instruction.contains("tham khảo"));
        assertTrue(instruction.contains("for reference only"));
    }

    @Test
    void throwsWhenRulesFileDoesNotExist() {
        ChatbotProperties properties = new ChatbotProperties();
        properties.setRulesResource("classpath:chatbot/does-not-exist.md");
        ChatbotRulesLoader loader = new ChatbotRulesLoader(new DefaultResourceLoader(), properties);

        assertThrows(IllegalStateException.class, loader::loadSystemInstruction);
    }
}
