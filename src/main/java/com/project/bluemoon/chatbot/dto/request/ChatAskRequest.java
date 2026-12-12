package com.project.bluemoon.chatbot.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record ChatAskRequest(
        @NotBlank(message = "message must not be blank")
        @Size(max = 1000, message = "message must be at most 1000 characters")
        String message,
        @Valid
        @Size(max = 6, message = "history must contain at most 6 messages")
        List<@NotNull(message = "history item must not be null") @Valid ChatHistoryItem> history
) {
}
