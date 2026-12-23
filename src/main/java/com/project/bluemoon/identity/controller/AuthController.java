package com.project.bluemoon.identity.controller;

import com.project.bluemoon.identity.dto.request.ChangePasswordRequest;
import com.project.bluemoon.identity.dto.request.LoginRequest;
import com.project.bluemoon.identity.dto.request.RefreshTokenRequest;
import com.project.bluemoon.identity.dto.request.RegisterRequest;
import com.project.bluemoon.identity.dto.response.AuthCapabilitiesResponse;
import com.project.bluemoon.identity.dto.response.AuthResponse;
import com.project.bluemoon.identity.dto.response.AuthUserResponse;
import com.project.bluemoon.identity.dto.response.MessageResponse;
import com.project.bluemoon.identity.dto.response.UserProfileResponse;
import com.project.bluemoon.identity.service.AuthCookieProperties;
import com.project.bluemoon.identity.service.AuthRateLimiter;
import com.project.bluemoon.identity.service.AuthService;
import com.project.bluemoon.identity.service.AuthSessionResult;
import com.project.bluemoon.identity.service.RefreshTokenReuseException;
import com.project.bluemoon.identity.service.RegistrationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final RegistrationService registrationService;
    private final AuthCookieProperties cookieProperties;
    private final AuthRateLimiter rateLimiter;

    public AuthController(AuthService authService,
                          RegistrationService registrationService,
                          AuthCookieProperties cookieProperties) {
        this(authService, registrationService, cookieProperties, null);
    }

    @Autowired
    public AuthController(AuthService authService,
                          RegistrationService registrationService,
                          AuthCookieProperties cookieProperties,
                          AuthRateLimiter rateLimiter) {
        this.authService = authService;
        this.registrationService = registrationService;
        this.cookieProperties = cookieProperties;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request,
                                              HttpServletRequest httpRequest,
                                              HttpServletResponse response) {
        if (rateLimiter != null) {
            rateLimiter.checkLogin(httpRequest.getRemoteAddr(), request.getUsername());
        }
        AuthSessionResult result = authService.login(request, httpRequest.getRemoteAddr());
        setRefreshCookie(response, result.refreshToken(), result.refreshCookieMaxAgeSeconds());
        return ResponseEntity.ok(result.response());
    }

    @PostMapping("/register")
    public ResponseEntity<AuthUserResponse> register(@Valid @RequestBody RegisterRequest request,
                                                     HttpServletRequest httpRequest) {
        if (rateLimiter != null) {
            rateLimiter.checkRegister(httpRequest.getRemoteAddr());
        }
        AuthUserResponse response = registrationService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(
            @RequestBody(required = false) RefreshTokenRequest request,
            @CookieValue(name = AuthService.REFRESH_COOKIE_NAME, required = false) String cookieToken,
            HttpServletResponse response) {
        String refreshToken = StringUtils.hasText(cookieToken)
                ? cookieToken
                : (request != null ? request.getRefreshToken() : null);
        try {
            AuthSessionResult result = authService.refresh(refreshToken);
            setRefreshCookie(response, result.refreshToken(), result.refreshCookieMaxAgeSeconds());
            return ResponseEntity.ok(result.response());
        } catch (RefreshTokenReuseException ex) {
            clearRefreshCookie(response);
            throw ex;
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<MessageResponse> logout(
            @RequestBody(required = false) RefreshTokenRequest request,
            @CookieValue(name = AuthService.REFRESH_COOKIE_NAME, required = false) String cookieToken,
            HttpServletResponse response) {
        String refreshToken = StringUtils.hasText(cookieToken)
                ? cookieToken
                : (request != null ? request.getRefreshToken() : null);
        MessageResponse message = authService.logout(refreshToken);
        clearRefreshCookie(response);
        return ResponseEntity.ok(message);
    }

    @PostMapping("/logout-all")
    public ResponseEntity<MessageResponse> logoutAll(HttpServletResponse response) {
        MessageResponse message = authService.logoutAll();
        clearRefreshCookie(response);
        return ResponseEntity.ok(message);
    }

    @PostMapping("/change-password")
    public ResponseEntity<MessageResponse> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletResponse response) {
        MessageResponse message = authService.changePassword(request);
        clearRefreshCookie(response);
        return ResponseEntity.ok(message);
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> getCurrentUser() {
        return ResponseEntity.ok(authService.getCurrentUser());
    }

    @GetMapping("/me/capabilities")
    public ResponseEntity<AuthCapabilitiesResponse> getCurrentUserCapabilities() {
        return ResponseEntity.ok(authService.getCurrentUserCapabilities());
    }

    private void setRefreshCookie(HttpServletResponse response, String refreshToken, long maxAgeSeconds) {
        ResponseCookie cookie = ResponseCookie.from(AuthService.REFRESH_COOKIE_NAME, refreshToken)
                .httpOnly(true)
                .secure(cookieProperties.isRefreshCookieSecure())
                .sameSite("Lax")
                .path(cookieProperties.getRefreshCookiePath())
                .maxAge(maxAgeSeconds)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearRefreshCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(AuthService.REFRESH_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(cookieProperties.isRefreshCookieSecure())
                .sameSite("Lax")
                .path(cookieProperties.getRefreshCookiePath())
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
