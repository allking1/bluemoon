package com.project.bluemoon.residency.dto.response;

import java.util.List;

public record HouseholdChangePageResponse(
        List<HouseholdChangeResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages) {
}
