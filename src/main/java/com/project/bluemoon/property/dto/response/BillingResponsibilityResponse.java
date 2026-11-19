package com.project.bluemoon.property.dto.response;

import com.project.bluemoon.property.entity.ResponsibilityType;
import java.time.Instant;
import java.time.LocalDate;

public record BillingResponsibilityResponse(
        Long id,
        Long unitId,
        Long responsiblePersonId,
        ResponsibilityType responsibilityType,
        Long ownershipId,
        LocalDate validFrom,
        LocalDate validTo,
        String evidenceRef,
        Instant recordedAt,
        Long closedByAccountId,
        Instant closedAt
) {}
