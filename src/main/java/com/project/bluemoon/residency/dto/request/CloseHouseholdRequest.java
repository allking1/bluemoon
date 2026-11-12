package com.project.bluemoon.residency.dto.request;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

public record CloseHouseholdRequest(@NotNull LocalDate closedOn) {
}
