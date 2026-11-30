package com.project.bluemoon.chatbot.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ChatHistoryItem(
        @NotNull(message = "role must not be null")
        ChatRole role,
        @NotBlank(message = "content must not be blank")
        @Size(max = 1500, message = "content must be at most 1500 characters")
        String content
) {
}
