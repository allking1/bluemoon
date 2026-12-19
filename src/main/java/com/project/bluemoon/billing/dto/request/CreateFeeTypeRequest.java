package com.project.bluemoon.billing.dto.request;

import com.project.bluemoon.billing.entity.CalculationMethod;
import com.project.bluemoon.billing.entity.QuantitySource;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateFeeTypeRequest(
        @NotBlank(message = "feeCode is required")
        @Size(max = 40, message = "feeCode must be at most 40 characters")
        String feeCode,

        @NotBlank(message = "feeName is required")
        @Size(max = 150, message = "feeName must be at most 150 characters")
        String feeName,

        @NotNull(message = "calculationMethod is required")
        CalculationMethod calculationMethod,

        @NotBlank(message = "unitOfMeasure is required")
        @Size(max = 24, message = "unitOfMeasure must be at most 24 characters")
        String unitOfMeasure,

        @NotNull(message = "mandatory is required")
        Boolean mandatory,

        @NotNull(message = "active is required")
        Boolean active,

        QuantitySource quantitySource
) {
    public CreateFeeTypeRequest(String feeCode, String feeName, CalculationMethod calculationMethod,
                                String unitOfMeasure, Boolean mandatory, Boolean active) {
        this(feeCode, feeName, calculationMethod, unitOfMeasure, mandatory, active, null);
    }
}
