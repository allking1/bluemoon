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
import com.project.bluemoon.identity.service.AuthService;
import com.project.bluemoon.identity.service.RegistrationService;
import com.project.bluemoon.security.UserPrincipal;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final RegistrationService registrationService;

    public AuthController(AuthService authService, RegistrationService registrationService) {
        this.authService = authService;
        this.registrationService = registrationService;
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request,
                                              HttpServletResponse response) {
        AuthResponse authResponse = authService.login(request, response);
        return ResponseEntity.ok(authResponse);
    }

    @PostMapping("/register")
    public ResponseEntity<AuthUserResponse> register(@Valid @RequestBody RegisterRequest request) {
        AuthUserResponse response = registrationService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(
            @RequestBody(required = false) RefreshTokenRequest request,
            @CookieValue(name = AuthService.REFRESH_COOKIE_NAME, required = false) String cookieToken,
            HttpServletResponse response) {
        String refreshToken = (request != null && StringUtils.hasText(request.getRefreshToken()))
                ? request.getRefreshToken()
                : cookieToken;
        AuthResponse authResponse = authService.refresh(refreshToken, response);
        return ResponseEntity.ok(authResponse);
    }

    @PostMapping("/logout")
    public ResponseEntity<MessageResponse> logout(
            @RequestBody(required = false) RefreshTokenRequest request,
            @CookieValue(name = AuthService.REFRESH_COOKIE_NAME, required = false) String cookieToken,
            HttpServletResponse response) {
        String refreshToken = (request != null && StringUtils.hasText(request.getRefreshToken()))
                ? request.getRefreshToken()
                : cookieToken;
        MessageResponse message = authService.logout(refreshToken, response);
        return ResponseEntity.ok(message);
    }

    @PostMapping("/logout-all")
    public ResponseEntity<MessageResponse> logoutAll(
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletResponse response) {
        MessageResponse message = authService.logoutAll(principal.getId(), response);
        return ResponseEntity.ok(message);
    }

    @PostMapping("/change-password")
    public ResponseEntity<MessageResponse> changePassword(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletResponse response) {
        MessageResponse message = authService.changePassword(principal.getId(), request, response);
        return ResponseEntity.ok(message);
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> getCurrentUser(
            @AuthenticationPrincipal UserPrincipal principal) {
        UserProfileResponse profile = authService.getCurrentUser(principal.getId());
        return ResponseEntity.ok(profile);
    }

    @GetMapping("/me/capabilities")
    public ResponseEntity<AuthCapabilitiesResponse> getCurrentUserCapabilities(
            @AuthenticationPrincipal UserPrincipal principal) {
        AuthCapabilitiesResponse capabilities = authService.getCurrentUserCapabilities(principal.getId());
        return ResponseEntity.ok(capabilities);
    }
}
