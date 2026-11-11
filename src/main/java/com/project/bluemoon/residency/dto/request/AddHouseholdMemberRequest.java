package com.project.bluemoon.residency.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;

public record AddHouseholdMemberRequest(
        @NotNull @Positive Long personId,
        @NotNull LocalDate validFrom) {
}
