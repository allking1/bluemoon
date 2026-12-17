package com.project.bluemoon.billing.dto.response;

import com.project.bluemoon.billing.entity.CalculationMethod;
import java.math.BigDecimal;

public record InvoiceLineResponse(
        Long id,
        int lineNumber,
        Long feeTypeId,
        Long feeRateId,
        String descriptionSnapshot,
        CalculationMethod calculationMethodSnapshot,
        String unitOfMeasureSnapshot,
        BigDecimal quantity,
        BigDecimal unitPrice,
        BigDecimal amount,
        BigDecimal paidAmount,
        BigDecimal remainingAmount
) {}
