package com.project.bluemoon.billing.dto.request;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

public record CloseFeeRateRequest(
        @NotNull(message = "validTo is required")
        LocalDate validTo
) {}