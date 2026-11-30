package com.project.bluemoon.chatbot.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "bluemoon.chatbot")
public class ChatbotProperties {

    private String apiKey = "";
    private String model = "gemini-2.5-flash";
    private String baseUrl = "https://generativelanguage.googleapis.com";
    private String rulesResource = "classpath:chatbot/business-rules.md";
    private int timeoutSeconds = 20;
    private int maxOutputTokens = 512;
    private int rateLimitPerMinute = 6;

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey != null ? apiKey : "";
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        if (model != null && !model.isBlank()) {
            this.model = model.trim();
        }
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        if (baseUrl != null && !baseUrl.isBlank()) {
            this.baseUrl = baseUrl.trim().replaceAll("/+$", "");
        }
    }

    public String getRulesResource() {
        return rulesResource;
    }

    public void setRulesResource(String rulesResource) {
        if (rulesResource != null && !rulesResource.isBlank()) {
            this.rulesResource = rulesResource.trim();
        }
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public void setTimeoutSeconds(int timeoutSeconds) {
        if (timeoutSeconds > 0) {
            this.timeoutSeconds = timeoutSeconds;
        }
    }

    public int getMaxOutputTokens() {
        return maxOutputTokens;
    }

    public void setMaxOutputTokens(int maxOutputTokens) {
        if (maxOutputTokens > 0) {
            this.maxOutputTokens = maxOutputTokens;
        }
    }

    public int getRateLimitPerMinute() {
        return rateLimitPerMinute;
    }

    public void setRateLimitPerMinute(int rateLimitPerMinute) {
        if (rateLimitPerMinute > 0) {
            this.rateLimitPerMinute = rateLimitPerMinute;
        }
    }

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }
}
