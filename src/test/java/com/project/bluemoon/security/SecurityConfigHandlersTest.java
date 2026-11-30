package com.project.bluemoon.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.config.AppConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class SecurityConfigHandlersTest {

    private final ObjectMapper objectMapper = new AppConfig().objectMapper();
    private final SecurityConfig securityConfig = new SecurityConfig(mock(JwtAuthenticationFilter.class), objectMapper);

    @Test
    @DisplayName("AuthenticationEntryPoint trả về 401 ProblemDetail có code UNAUTHORIZED")
    void authenticationEntryPoint_IncludesUnauthorizedCode() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        securityConfig.customAuthenticationEntryPoint()
                .commence(request, response, new InsufficientAuthenticationException("Missing token"));

        assertEquals(401, response.getStatus());
        assertNotNull(response.getContentType());
        assertTrue(response.getContentType().startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE));

        JsonNode body = objectMapper.readTree(response.getContentAsString());
        assertEquals(401, body.get("status").asInt());
        assertEquals("Unauthorized", body.get("title").asText());
        assertEquals("UNAUTHORIZED", body.get("code").asText());
        assertEquals("UNAUTHORIZED", body.get("errorCode").asText());
        assertFalse(body.has("properties"));
        assertFalse(body.has("type"));
        assertNotNull(body.get("timestamp"));
        assertTrue(body.get("timestamp").isTextual());
    }

    @Test
    @DisplayName("AccessDeniedHandler trả về 403 ProblemDetail có code FORBIDDEN")
    void accessDeniedHandler_IncludesForbiddenCode() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        securityConfig.customAccessDeniedHandler()
                .handle(request, response, new AccessDeniedException("Forbidden"));

        assertEquals(403, response.getStatus());
        assertNotNull(response.getContentType());
        assertTrue(response.getContentType().startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE));

        JsonNode body = objectMapper.readTree(response.getContentAsString());
        assertEquals(403, body.get("status").asInt());
        assertEquals("Access Denied", body.get("title").asText());
        assertEquals("FORBIDDEN", body.get("code").asText());
        assertEquals("FORBIDDEN", body.get("errorCode").asText());
        assertFalse(body.has("properties"));
        assertFalse(body.has("type"));
        assertNotNull(body.get("timestamp"));
        assertTrue(body.get("timestamp").isTextual());
    }
}
