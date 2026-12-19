package com.project.bluemoon.collection.dto.response;

import com.project.bluemoon.collection.entity.ReceiptPurposeType;
import java.math.BigDecimal;

public record PaymentRequestItemResponse(
        Long id,
        ReceiptPurposeType purposeType,
        Long invoiceId,
        Long invoiceLineId,
        Long campaignId,
        Long householdId,
        BigDecimal amount,
        String descriptionSnapshot) {}
