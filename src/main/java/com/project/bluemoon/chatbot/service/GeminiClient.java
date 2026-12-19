package com.project.bluemoon.chatbot.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.chatbot.dto.request.ChatHistoryItem;
import com.project.bluemoon.chatbot.dto.request.ChatRole;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Gọi Gemini REST API bằng {@link RestClient} có sẵn của Spring WebMVC, không cần thêm SDK ngoài.
 * API key luôn gửi qua header {@code x-goog-api-key} để không bị lộ trên URL hoặc log.
 */
@Component
public class GeminiClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiClient.class);

    private final ChatbotProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    @Autowired
    public GeminiClient(ChatbotProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        Duration timeout = Duration.ofSeconds(properties.getTimeoutSeconds());
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);
        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }

    GeminiClient(ChatbotProperties properties, ObjectMapper objectMapper, RestClient restClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = restClient;
    }

    public String generateAnswer(String systemInstruction, List<ChatHistoryItem> history, String userMessage) {
        String payload = serializePayload(systemInstruction, history, userMessage);
        byte[] responseBytes;
        try {
            // Đọc dạng byte[] để không lỗi UnknownContentTypeException khi upstream trả thiếu Content-Type hoặc application/octet-stream.
            responseBytes = restClient.post()
                    .uri(properties.getBaseUrl() + "/v1beta/models/{model}:generateContent",
                            properties.getModel())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .header("x-goog-api-key", properties.getApiKey())
                    .body(payload)
                    .retrieve()
                    .body(byte[].class);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            log.warn("Gemini API returned HTTP {} for model {}", status, properties.getModel());
            if (status == 429) {
                throw new ConflictException(
                        ChatbotErrors.CHAT_RATE_LIMIT_EXCEEDED,
                        "Gemini API rate limit exceeded");
            }
            throw new BusinessException(
                    ChatbotErrors.CHAT_PROVIDER_UNAVAILABLE,
                    "Chatbot provider is temporarily unavailable");
        } catch (RestClientException ex) {
            log.error("Failed to call Gemini API for model {}: {}", properties.getModel(), ex.getMessage());
            throw new BusinessException(
                    ChatbotErrors.CHAT_PROVIDER_UNAVAILABLE,
                    "Chatbot provider is temporarily unavailable");
        }

        String responseBody = responseBytes == null
                ? ""
                : new String(responseBytes, StandardCharsets.UTF_8);
        return extractAnswerText(responseBody);
    }

    private String serializePayload(String systemInstruction, List<ChatHistoryItem> history, String userMessage) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("system_instruction", Map.of("parts", List.of(Map.of("text", systemInstruction))));

        List<Map<String, Object>> contents = new ArrayList<>();
        if (history != null) {
            for (ChatHistoryItem item : history) {
                String geminiRole = item.role() == ChatRole.ASSISTANT ? "model" : "user";
                contents.add(Map.of(
                        "role", geminiRole,
                        "parts", List.of(Map.of("text", item.content().trim()))
                ));
            }
        }
        contents.add(Map.of(
                "role", "user",
                "parts", List.of(Map.of("text", userMessage))
        ));
        body.put("contents", contents);

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("maxOutputTokens", properties.getMaxOutputTokens());
        if (!properties.getThinkingLevel().isBlank()) {
            generationConfig.put("thinkingConfig", Map.of("thinkingLevel", properties.getThinkingLevel()));
        }
        body.put("generationConfig", generationConfig);

        try {
            return objectMapper.writeValueAsString(body);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize Gemini request payload", ex);
        }
    }

    private String extractAnswerText(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            throw new BusinessException(ChatbotErrors.CHAT_EMPTY_RESPONSE, "Chatbot returned an empty response");
        }
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode candidate = root.path("candidates").path(0);
            String finishReason = candidate.path("finishReason").asText("");
            if ("SAFETY".equals(finishReason)
                    || "BLOCKLIST".equals(finishReason)
                    || "PROHIBITED_CONTENT".equals(finishReason)) {
                log.warn("Gemini blocked response with finishReason={} for model {}", finishReason, properties.getModel());
                throw new BusinessException(ChatbotErrors.CHAT_EMPTY_RESPONSE, "Chatbot response was blocked by safety policy");
            }
            if ("MAX_TOKENS".equals(finishReason)) {
                log.warn("Gemini truncated response due to MAX_TOKENS ({}) for model {}",
                        properties.getMaxOutputTokens(), properties.getModel());
            }
            JsonNode parts = candidate.path("content").path("parts");
            if (!parts.isArray() || parts.isEmpty()) {
                throw new BusinessException(ChatbotErrors.CHAT_EMPTY_RESPONSE, "Chatbot returned an empty response");
            }
            StringBuilder answer = new StringBuilder();
            for (JsonNode part : parts) {
                if (part.path("thought").asBoolean(false)) {
                    continue;
                }
                String text = part.path("text").asText("");
                if (!text.isEmpty()) {
                    if (!answer.isEmpty()) {
                        answer.append('\n');
                    }
                    answer.append(text);
                }
            }
            String result = answer.toString().trim();
            if (result.isEmpty()) {
                throw new BusinessException(ChatbotErrors.CHAT_EMPTY_RESPONSE, "Chatbot returned an empty response");
            }
            return result;
        } catch (JsonProcessingException ex) {
            log.error("Failed to parse Gemini API response JSON for model {}", properties.getModel());
            throw new BusinessException(
                    ChatbotErrors.CHAT_PROVIDER_UNAVAILABLE,
                    "Chatbot provider returned an unreadable response");
        }
    }
}
