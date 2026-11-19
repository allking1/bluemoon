package com.project.bluemoon.property.dto.request;

import com.project.bluemoon.property.entity.UnitType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record UpdateUnitRequest(
        @NotBlank
        @Size(max = 40)
        @Pattern(regexp = "^\\s*[A-Za-z0-9_-]+\\s*$",
                message = "Unit code must contain only letters, digits, '-' or '_'")
        String unitCode,
        @NotNull @Min(-5) @Max(200) Short floorNumber,
        @NotNull UnitType unitType,
        @DecimalMin(value = "0.0", inclusive = false)
        @Digits(integer = 10, fraction = 2)
        BigDecimal billableAreaM2,
        @NotNull @Min(0) Long version
) {}