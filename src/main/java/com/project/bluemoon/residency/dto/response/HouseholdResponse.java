package com.project.bluemoon.residency.dto.response;

import com.project.bluemoon.residency.entity.HouseholdStatus;

import java.time.Instant;
import java.time.LocalDate;

public record HouseholdResponse(
        Long householdId,
        String householdCode,
        HouseholdStatus status,
        Long headMembershipId,
        Long headPersonId,
        LocalDate validFrom,
        LocalDate closedOn,
        Instant createdAt) {
}
