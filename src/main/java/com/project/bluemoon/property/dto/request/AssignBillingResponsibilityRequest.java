package com.project.bluemoon.property.dto.request;

import com.project.bluemoon.property.entity.ResponsibilityType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record AssignBillingResponsibilityRequest(
        @NotNull Long responsiblePersonId,
        @NotNull ResponsibilityType responsibilityType,
        Long ownershipId,
        @NotNull LocalDate validFrom,
        LocalDate validTo,
        @Size(max = 255) String evidenceRef
) {}