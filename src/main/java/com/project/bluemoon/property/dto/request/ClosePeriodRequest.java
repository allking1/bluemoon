package com.project.bluemoon.property.dto.request;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
public record ClosePeriodRequest(@NotNull LocalDate validTo) {}
