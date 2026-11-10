package com.project.bluemoon.identity.dto.response;

import java.time.Instant;

public class MessageResponse {

    private String message;
    private Instant timestamp;

    public MessageResponse() {
        this.timestamp = Instant.now();
    }

    public MessageResponse(String message) {
        this.message = message;
        this.timestamp = Instant.now();
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }
}
