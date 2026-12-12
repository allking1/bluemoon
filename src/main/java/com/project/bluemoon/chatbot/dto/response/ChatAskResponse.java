package com.project.bluemoon.chatbot.dto.response;

import java.time.Instant;

public record ChatAskResponse(
        String answer,
        String model,
        Instant answeredAt
) {
}
