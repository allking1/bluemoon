package com.project.bluemoon.chatbot.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.chatbot.dto.request.ChatHistoryItem;
import com.project.bluemoon.chatbot.dto.request.ChatRole;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GeminiClientTest {

    private ChatbotProperties properties;
    private MockRestServiceServer server;
    private GeminiClient client;

    @BeforeEach
    void setUp() {
        properties = new ChatbotProperties();
        properties.setApiKey("test-secret-api-key");
        properties.setModel("gemini-3-flash-preview");
        properties.setBaseUrl("https://generativelanguage.googleapis.com");
        properties.setMaxOutputTokens(2048);
        properties.setThinkingLevel("low");

        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new GeminiClient(properties, new ObjectMapper(), builder.build());
    }

    @Test
    void sendsSystemInstructionHistoryAndApiKeyHeaderThenParsesAnswer() {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3-flash-preview:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-secret-api-key"))
                .andExpect(jsonPath("$.system_instruction.parts[0].text").value("RULES_MD"))
                .andExpect(jsonPath("$.contents[0].role").value("user"))
                .andExpect(jsonPath("$.contents[0].parts[0].text").value("Cau hoi cu"))
                .andExpect(jsonPath("$.contents[1].role").value("model"))
                .andExpect(jsonPath("$.contents[1].parts[0].text").value("Tra loi cu"))
                .andExpect(jsonPath("$.contents[2].role").value("user"))
                .andExpect(jsonPath("$.contents[2].parts[0].text").value("Ai chiu phi?"))
                .andExpect(jsonPath("$.generationConfig.maxOutputTokens").value(2048))
                .andExpect(jsonPath("$.generationConfig.thinkingConfig.thinkingLevel").value("low"))
                .andRespond(withSuccess(
                        "{\"candidates\":[{\"content\":{\"parts\":[{\"thought\":true,\"text\":\"internal reasoning\"},{\"text\":\"Chu so huu chiu phi.\"}]}}]}",
                        MediaType.APPLICATION_JSON));

        String answer = client.generateAnswer(
                "RULES_MD",
                List.of(
                        new ChatHistoryItem(ChatRole.USER, "Cau hoi cu"),
                        new ChatHistoryItem(ChatRole.ASSISTANT, "Tra loi cu")),
                "Ai chiu phi?");

        assertEquals("Chu so huu chiu phi.", answer);
        server.verify();
    }

    @Test
    void mapsHttp429FromFreeTierToRateLimitConflict() {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3-flash-preview:generateContent"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"message\":\"Quota exceeded for quota metric\"}}"));

        ConflictException ex = assertThrows(
                ConflictException.class,
                () -> client.generateAnswer("RULES", List.of(), "Hello"));

        assertEquals(ChatbotErrors.CHAT_RATE_LIMIT_EXCEEDED, ex.getCode());
        assertFalse(ex.getMessage().contains("test-secret-api-key"));
    }

    @Test
    void mapsProviderServerErrorToSafeUnavailableExceptionWithoutLeakingDetails() {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3-flash-preview:generateContent"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"message\":\"Internal Google backend stacktrace\"}}"));

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> client.generateAnswer("RULES", List.of(), "Hello"));

        assertEquals(ChatbotErrors.CHAT_PROVIDER_UNAVAILABLE, ex.getCode());
        assertFalse(ex.getMessage().contains("Google"));
        assertFalse(ex.getMessage().contains("test-secret-api-key"));
    }

    @Test
    void throwsEmptyResponseWhenCandidatesMissing() {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3-flash-preview:generateContent"))
                .andRespond(withSuccess("{\"candidates\":[]}", MediaType.APPLICATION_JSON));

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> client.generateAnswer("RULES", List.of(), "Hello"));

        assertEquals(ChatbotErrors.CHAT_EMPTY_RESPONSE, ex.getCode());
    }

    @Test
    void throwsEmptyResponseWhenBlockedBySafetyFinishReason() {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3-flash-preview:generateContent"))
                .andRespond(withSuccess(
                        "{\"candidates\":[{\"finishReason\":\"SAFETY\"}]}",
                        MediaType.APPLICATION_JSON));

        BusinessException ex = assertThrows(
                BusinessException.class,
                () -> client.generateAnswer("RULES", List.of(), "Hello"));

        assertEquals(ChatbotErrors.CHAT_EMPTY_RESPONSE, ex.getCode());
    }

    @Test
    void parsesValidJsonResponseEvenWhenContentTypeIsOctetStream() {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3-flash-preview:generateContent"))
                .andRespond(withSuccess(
                        "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Chủ sở hữu chịu phí.\"}]}}]}",
                        MediaType.APPLICATION_OCTET_STREAM));

        String answer = client.generateAnswer("RULES", List.of(), "Ai chịu phí?");

        assertEquals("Chủ sở hữu chịu phí.", answer);
        server.verify();
    }
}
