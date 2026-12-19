package com.project.bluemoon.identity.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "bluemoon.auth")
public class AuthCookieProperties {

    private boolean refreshCookieSecure = false;
    private String refreshCookiePath = "/api/v1/auth";

    public boolean isRefreshCookieSecure() {
        return refreshCookieSecure;
    }

    public void setRefreshCookieSecure(boolean refreshCookieSecure) {
        this.refreshCookieSecure = refreshCookieSecure;
    }

    public String getRefreshCookiePath() {
        return refreshCookiePath;
    }

    public void setRefreshCookiePath(String refreshCookiePath) {
        this.refreshCookiePath = (refreshCookiePath == null || refreshCookiePath.isBlank())
                ? "/api/v1/auth"
                : refreshCookiePath.trim();
    }
}
