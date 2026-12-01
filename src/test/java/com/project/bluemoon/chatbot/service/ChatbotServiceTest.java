package com.project.bluemoon.chatbot.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.project.bluemoon.chatbot.dto.request.ChatAskRequest;
import com.project.bluemoon.chatbot.dto.request.ChatHistoryItem;
import com.project.bluemoon.chatbot.dto.request.ChatRole;
import com.project.bluemoon.chatbot.dto.response.ChatAskResponse;
import com.project.bluemoon.security.CurrentAccount;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

class ChatbotServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-11-30T15:30:00Z");

    private CurrentAccount currentAccount;
    private ChatbotProperties properties;
    private ChatbotRulesLoader rulesLoader;
    private ChatbotRateLimiter rateLimiter;
    private ChatInputSanitizer inputSanitizer;
    private GeminiClient geminiClient;
    private ChatbotService service;

    @BeforeEach
    void setUp() {
        currentAccount = mock(CurrentAccount.class);
        properties = new ChatbotProperties();
        properties.setApiKey("valid-key");
        properties.setModel("gemini-3-flash-preview");
        rulesLoader = mock(ChatbotRulesLoader.class);
        rateLimiter = mock(ChatbotRateLimiter.class);
        inputSanitizer = new ChatInputSanitizer();
        geminiClient = mock(GeminiClient.class);

        service = new ChatbotService(
                currentAccount,
                properties,
                rulesLoader,
                rateLimiter,
                inputSanitizer,
                geminiClient,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    }

    @Test
    void askReturnsAnswerForActiveAccountAndMasksPiiBeforeCallingGemini() {
        List<ChatHistoryItem> history = List.of(new ChatHistoryItem(ChatRole.USER, "SDT 0912345678"));
        List<ChatHistoryItem> expectedSanitizedHistory = List.of(new ChatHistoryItem(ChatRole.USER, "SDT [SĐT_ĐÃ_ẨN]"));
        when(currentAccount.requireActive()).thenReturn(42L);
        when(rulesLoader.loadSystemInstruction()).thenReturn("SYSTEM_RULES");
        when(geminiClient.generateAnswer("SYSTEM_RULES", expectedSanitizedHistory, "CCCD [CCCD_ĐÃ_ẨN] ai chiu phi?"))
                .thenReturn("Chu so huu chiu phi.");

        ChatAskResponse response = service.ask(new ChatAskRequest("  CCCD 079192000456 ai chiu phi?  ", history));

        assertEquals("Chu so huu chiu phi.", response.answer());
        assertEquals("gemini-3-flash-preview", response.model());
        assertEquals(FIXED_NOW, response.answeredAt());
        verify(rateLimiter).checkAndRecord(42L);
    }

    @Test
    void askRejectsNonActiveAccountBeforeCallingProvider() {
        when(currentAccount.requireActive()).thenThrow(new AccessDeniedException("Not active"));

        assertThrows(AccessDeniedException.class, () -> service.ask(new ChatAskRequest("Hello", null)));
        verifyNoInteractions(rateLimiter, rulesLoader, geminiClient);
    }

    @Test
    void askFailsFastWhenApiKeyNotConfigured() {
        properties.setApiKey("");
        when(currentAccount.requireActive()).thenReturn(42L);

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> service.ask(new ChatAskRequest("Hello", null)));

        assertEquals(ChatbotErrors.CHAT_SERVICE_NOT_CONFIGURED, ex.getCode());
        verifyNoInteractions(rateLimiter, geminiClient);
    }

    @Test
    void askStopsWhenRateLimited() {
        when(currentAccount.requireActive()).thenReturn(42L);
        doThrow(new ConflictException(ChatbotErrors.CHAT_RATE_LIMIT_EXCEEDED, "Limit"))
                .when(rateLimiter).checkAndRecord(42L);

        ConflictException ex = assertThrows(
                ConflictException.class,
                () -> service.ask(new ChatAskRequest("Hello", null)));

        assertEquals(ChatbotErrors.CHAT_RATE_LIMIT_EXCEEDED, ex.getCode());
        verifyNoInteractions(geminiClient);
    }
}
