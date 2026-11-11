package com.project.bluemoon.property.dto.response;

import com.project.bluemoon.property.entity.ResponsibilityType;
import com.project.bluemoon.property.entity.UnitType;
import java.math.BigDecimal;
import java.time.LocalDate;


public record BillingRecipientSnapshot(
        Long unitId,
        String unitCode,
        UnitType unitType,
        BigDecimal billableAreaM2,
        Long responsibilityId,
        Long responsiblePersonId,
        ResponsibilityType responsibilityType,
        Long ownershipId,
        LocalDate validFrom,
        LocalDate validTo
) {}