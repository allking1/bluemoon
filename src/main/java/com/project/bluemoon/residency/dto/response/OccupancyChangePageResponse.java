package com.project.bluemoon.residency.dto.response;

import java.util.List;

public record OccupancyChangePageResponse(List<OccupancyChangeResponse> items, int page,
                                          int size, long totalElements, int totalPages) {}
