package com.project.bluemoon.collection.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectPaymentRequestRequest(
        @NotBlank @Size(max = 255) String reason) {}
