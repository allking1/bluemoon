package com.project.bluemoon.billing.dto.request;

import com.project.bluemoon.billing.entity.CalculationMethod;
import com.project.bluemoon.billing.entity.QuantitySource;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateFeeTypeRequest(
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

        @NotNull(message = "version is required")
        @Min(value = 0, message = "version must be >= 0")
        Long version,

        QuantitySource quantitySource
) {
    public UpdateFeeTypeRequest(String feeName, CalculationMethod calculationMethod, String unitOfMeasure,
                                Boolean mandatory, Boolean active, Long version) {
        this(feeName, calculationMethod, unitOfMeasure, mandatory, active, version, null);
    }
}
