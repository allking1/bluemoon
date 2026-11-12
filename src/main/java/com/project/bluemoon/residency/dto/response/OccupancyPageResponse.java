package com.project.bluemoon.residency.dto.response;

import java.util.List;

public record OccupancyPageResponse(List<OccupancyResponse> items, int page, int size,
                                    long totalElements, int totalPages) {}
