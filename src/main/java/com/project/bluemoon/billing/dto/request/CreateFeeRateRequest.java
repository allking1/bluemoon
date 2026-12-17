package com.project.bluemoon.billing.dto.request;

import com.project.bluemoon.property.api.UnitType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateFeeRateRequest(
        @NotNull(message = "unitType is required")
        UnitType unitType,

        @NotNull(message = "unitPrice is required")
        @DecimalMin(value = "0.0001", message = "unitPrice must be strictly positive")
        @Digits(integer = 14, fraction = 4, message = "unitPrice has invalid precision")
        BigDecimal unitPrice,

        @NotNull(message = "validFrom is required")
        LocalDate validFrom,

        LocalDate validTo
) {}
