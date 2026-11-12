package com.project.bluemoon.residency.dto.response;

import com.project.bluemoon.residency.entity.HouseholdChangeType;
import java.time.Instant;
import java.time.LocalDate;

public record HouseholdChangeResponse(
        Long changeId,
        Long householdId,
        HouseholdChangeType type,
        LocalDate effectiveOn,
        Long sourceMembershipId,
        Long targetMembershipId,
        Long sourcePersonId,
        Long targetPersonId,
        Long recordedByAccountId,
        Instant recordedAt,
        Long cancelledByAccountId,
        Instant cancelledAt) {
}
