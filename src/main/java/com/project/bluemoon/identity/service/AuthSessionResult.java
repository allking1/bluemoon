package com.project.bluemoon.identity.service;

import com.project.bluemoon.identity.dto.response.AuthResponse;

public record AuthSessionResult(
        AuthResponse response,
        String refreshToken,
        long refreshCookieMaxAgeSeconds
) {
}
