package com.project.bluemoon.residency.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CreateHouseholdRequest(
        @NotBlank @Size(max = 40) String householdCode,
        @NotNull @Positive Long headPersonId,
        @NotNull LocalDate validFrom) {
}
