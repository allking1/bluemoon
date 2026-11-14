package com.project.bluemoon.residency.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record AddHouseholdMemberRequest(
        @NotNull @Positive Long personId,
        @NotNull LocalDate validFrom,
        @Size(max = 100) String relationshipToHead) {

    public AddHouseholdMemberRequest(Long personId, LocalDate validFrom) {
        this(personId, validFrom, null);
    }
}
