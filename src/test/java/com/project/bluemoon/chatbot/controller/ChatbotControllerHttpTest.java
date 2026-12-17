package com.project.bluemoon.chatbot.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.bluemoon.chatbot.dto.request.ChatAskRequest;
import com.project.bluemoon.chatbot.dto.response.ChatAskResponse;
import com.project.bluemoon.chatbot.service.ChatbotErrors;
import com.project.bluemoon.chatbot.service.ChatbotService;
import com.project.bluemoon.shared.exception.BusinessException;
import com.project.bluemoon.shared.exception.ConflictException;
import com.project.bluemoon.shared.exception.GlobalExceptionHandler;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

class ChatbotControllerHttpTest {

    private final ChatbotService service = mock(ChatbotService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new ChatbotController(service))
                .setValidator(validator)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void askReturnsOkResponse() throws Exception {
        when(service.ask(any(ChatAskRequest.class))).thenReturn(new ChatAskResponse(
                "Chu so huu chiu phi.",
                "gemini-3-flash-preview",
                Instant.parse("2026-11-30T15:30:00Z")));

        mvc.perform(post("/api/v1/chatbot/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Ai chiu phi?\",\"history\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Chu so huu chiu phi."))
                .andExpect(jsonPath("$.model").value("gemini-3-flash-preview"))
                .andExpect(jsonPath("$.answeredAt").value("2026-11-30T15:30:00Z"));
    }

    @Test
    void blankMessageOrTooManyHistoryItemsReturns400BeforeService() throws Exception {
        mvc.perform(post("/api/v1/chatbot/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        String sevenItems = """
                {
                  "message": "Hop le",
                  "history": [
                    {"role":"USER","content":"1"},
                    {"role":"ASSISTANT","content":"2"},
                    {"role":"USER","content":"3"},
                    {"role":"ASSISTANT","content":"4"},
                    {"role":"USER","content":"5"},
                    {"role":"ASSISTANT","content":"6"},
                    {"role":"USER","content":"7"}
                  ]
                }
                """;
        mvc.perform(post("/api/v1/chatbot/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sevenItems))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mvc.perform(post("/api/v1/chatbot/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Hop le\",\"history\":[{\"role\":\"SYSTEM\",\"content\":\"hack\"}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));

        verifyNoInteractions(service);
    }

    @Test
    void unauthenticatedMapsTo401AndNonActiveMapsTo403() throws Exception {
        when(service.ask(any(ChatAskRequest.class)))
                .thenThrow(new AuthenticationCredentialsNotFoundException("Yeu cau dang nhap"));
        mvc.perform(post("/api/v1/chatbot/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Hello\"}"))
                .andExpect(status().isUnauthorized());

        when(service.ask(any(ChatAskRequest.class)))
                .thenThrow(new AccessDeniedException("Tai khoan chua kich hoat"));
        mvc.perform(post("/api/v1/chatbot/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Hello\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void rateLimitMapsTo409AndProviderErrorMapsTo422WithCodes() throws Exception {
        when(service.ask(any(ChatAskRequest.class)))
                .thenThrow(new ConflictException(ChatbotErrors.CHAT_RATE_LIMIT_EXCEEDED, "Limit"));
        mvc.perform(post("/api/v1/chatbot/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Hello\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CHAT_RATE_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.errorCode").value("CHAT_RATE_LIMIT_EXCEEDED"));

        when(service.ask(any(ChatAskRequest.class)))
                .thenThrow(new BusinessException(ChatbotErrors.CHAT_PROVIDER_UNAVAILABLE, "Unavailable"));
        mvc.perform(post("/api/v1/chatbot/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Hello\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CHAT_PROVIDER_UNAVAILABLE"))
                .andExpect(jsonPath("$.errorCode").value("CHAT_PROVIDER_UNAVAILABLE"));
    }
}
