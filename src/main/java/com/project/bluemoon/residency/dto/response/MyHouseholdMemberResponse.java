package com.project.bluemoon.residency.dto.response;

import com.project.bluemoon.residency.entity.MemberRole;
import java.time.LocalDate;

public record MyHouseholdMemberResponse(
        Long membershipId,
        Long personId,
        String fullName,
        MemberRole role,
        String relationshipToHead,
        LocalDate validFrom,
        LocalDate validTo) {
}
