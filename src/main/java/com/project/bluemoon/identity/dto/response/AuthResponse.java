package com.project.bluemoon.identity.dto.response;

public class AuthResponse {

    private String accessToken;
    private long expiresIn;
    private AuthUserResponse user;

    public AuthResponse() {}

    public AuthResponse(String accessToken, long expiresIn, AuthUserResponse user) {
        this.accessToken = accessToken;
        this.expiresIn = expiresIn;
        this.user = user;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }

    public long getExpiresIn() {
        return expiresIn;
    }

    public void setExpiresIn(long expiresIn) {
        this.expiresIn = expiresIn;
    }

    public AuthUserResponse getUser() {
        return user;
    }

    public void setUser(AuthUserResponse user) {
        this.user = user;
    }
}
