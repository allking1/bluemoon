package com.project.bluemoon.billing.dto.response;

public record SkippedUnitGeneration(
        Long unitId,
        String unitCode,
        String reasonCode,
        String reasonMessage
) {}