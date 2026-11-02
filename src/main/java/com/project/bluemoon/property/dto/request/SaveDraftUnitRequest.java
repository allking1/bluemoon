package com.project.bluemoon.property.dto.request;

import com.project.bluemoon.property.entity.UnitType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record SaveDraftUnitRequest(
    @NotBlank @Size(max = 40) String unitCode,
    @NotNull Short floorNumber,
    @NotNull UnitType unitType,
    @DecimalMin(value = "0.0", inclusive = false)
    @Digits(integer = 10, fraction = 2) BigDecimal billableAreaM2
) { }