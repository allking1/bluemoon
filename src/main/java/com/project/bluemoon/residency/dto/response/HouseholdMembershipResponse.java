package com.project.bluemoon.residency.dto.response;

import com.project.bluemoon.residency.entity.MemberRole;
import java.time.Instant;
import java.time.LocalDate;

public record HouseholdMembershipResponse(
        Long membershipId,
        Long householdId,
        Long personId,
        MemberRole role,
        String relationshipToHead,
        LocalDate validFrom,
        LocalDate validTo,
        Instant recordedAt) {
}
