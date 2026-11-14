package com.project.bluemoon.residency.controller;

import com.project.bluemoon.property.dto.response.PageResponse;
import com.project.bluemoon.residency.dto.response.OccupancyResponse;
import com.project.bluemoon.residency.service.HouseholdOccupancyService;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/units/{unitId}/occupancies")
public class UnitOccupancyController {
    private final HouseholdOccupancyService service;

    public UnitOccupancyController(HouseholdOccupancyService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<PageResponse<OccupancyResponse>> list(@PathVariable long unitId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveOn,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(service.listForUnit(unitId, effectiveOn, page, size));
    }
}
