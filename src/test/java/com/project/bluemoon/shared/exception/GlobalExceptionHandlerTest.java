package com.project.bluemoon.shared.exception;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("BadCredentialsException giữ nguyên detail khi có message (ví dụ refresh reuse) và trả code UNAUTHORIZED")
    void handleBadCredentials_PreservesMessage() throws Exception {
        String reuseMsg = "Phát hiện refresh token đã qua sử dụng. Phiên đăng nhập đã bị thu hồi.";
        mockMvc.perform(get("/test/bad-credentials").param("message", reuseMsg))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status", is(401)))
                .andExpect(jsonPath("$.title", is("Unauthorized")))
                .andExpect(jsonPath("$.code", is("UNAUTHORIZED")))
                .andExpect(jsonPath("$.errorCode", is("UNAUTHORIZED")))
                .andExpect(jsonPath("$.detail", is(reuseMsg)));
    }

    @Test
    @DisplayName("BadCredentialsException dùng message mặc định khi message rỗng")
    void handleBadCredentials_BlankMessageUsesDefault() throws Exception {
        mockMvc.perform(get("/test/bad-credentials").param("message", "   "))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHORIZED")))
                .andExpect(jsonPath("$.detail", is("Tên đăng nhập hoặc mật khẩu không chính xác")));
    }

    @Test
    @DisplayName("AuthenticationException và AccessDeniedException trả về 401/403 kèm code tương ứng")
    void handleSecurityExceptions_IncludeCodes() throws Exception {
        mockMvc.perform(get("/test/auth-exception"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHORIZED")))
                .andExpect(jsonPath("$.errorCode", is("UNAUTHORIZED")));

        mockMvc.perform(get("/test/access-denied"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")))
                .andExpect(jsonPath("$.errorCode", is("FORBIDDEN")));

        mockMvc.perform(get("/test/locked"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title", is("Account Locked")))
                .andExpect(jsonPath("$.code", is("UNAUTHORIZED")));

        mockMvc.perform(get("/test/disabled"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title", is("Account Disabled")))
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));
    }

    @RestController
    private static class TestController {
        @GetMapping("/test/bad-credentials")
        public void badCredentials(@RequestParam String message) {
            throw new BadCredentialsException(message);
        }

        @GetMapping("/test/auth-exception")
        public void authException() {
            throw new AuthenticationCredentialsNotFoundException("Yêu cầu đăng nhập");
        }

        @GetMapping("/test/access-denied")
        public void accessDenied() {
            throw new AccessDeniedException("Forbidden");
        }

        @GetMapping("/test/locked")
        public void locked() {
            throw new LockedException("Locked");
        }

        @GetMapping("/test/disabled")
        public void disabled() {
            throw new DisabledException("Disabled");
        }
    }
}
