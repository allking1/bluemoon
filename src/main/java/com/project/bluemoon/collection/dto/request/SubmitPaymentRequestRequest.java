package com.project.bluemoon.collection.dto.request;

import jakarta.validation.constraints.Size;

public record SubmitPaymentRequestRequest(
        @Size(max = 100) String bankReference,
        @Size(max = 255) String note) {}
