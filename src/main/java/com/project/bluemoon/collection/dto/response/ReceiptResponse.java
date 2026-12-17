package com.project.bluemoon.collection.dto.response;

import com.project.bluemoon.collection.entity.ReceiptPurposeType;
import java.math.BigDecimal;

public record ReceiptResponse(
        Long id,
        String receiptNumber,
        ReceiptPurposeType purposeType,
        Long invoiceLineId,
        Long campaignId,
        Long householdId,
        BigDecimal amount
) {}