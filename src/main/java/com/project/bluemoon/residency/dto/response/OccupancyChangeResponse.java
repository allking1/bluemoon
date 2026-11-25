package com.project.bluemoon.residency.dto.response;

import com.project.bluemoon.residency.entity.OccupancyChangeType;
import java.time.Instant;
import java.time.LocalDate;

public record OccupancyChangeResponse(Long changeId, Long householdId, OccupancyChangeType type,
                                      LocalDate effectiveOn, Long sourceOccupancyId,
                                      Long targetOccupancyId, Long recordedByAccountId,
                                      Instant recordedAt, Long cancelledByAccountId,
                                      Instant cancelledAt) {}
