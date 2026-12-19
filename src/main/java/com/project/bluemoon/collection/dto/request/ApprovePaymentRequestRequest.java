package com.project.bluemoon.collection.dto.request;

import jakarta.validation.constraints.Size;
import java.time.Instant;

public record ApprovePaymentRequestRequest(
        @Size(max = 100) String bankReference,
        Instant receivedAt,
        @Size(max = 255) String note) {}
