package com.project.bluemoon.residency.dto.response;

import java.time.Instant;
import java.time.LocalDate;

public record OccupancyResponse(Long occupancyId, Long householdId, Long unitId,
                                LocalDate validFrom, LocalDate validTo,
                                Long recordedByAccountId, Instant recordedAt) {}
