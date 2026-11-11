package com.project.bluemoon.residency.dto.response;

import java.util.List;

public record HouseholdMembershipPageResponse(
        List<HouseholdMembershipResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}
