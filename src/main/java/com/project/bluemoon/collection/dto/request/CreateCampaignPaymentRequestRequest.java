package com.project.bluemoon.collection.dto.request;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

public record CreateCampaignPaymentRequestRequest(
        @NotNull @Positive @Digits(integer = 18, fraction = 0) BigDecimal amount
) {}
