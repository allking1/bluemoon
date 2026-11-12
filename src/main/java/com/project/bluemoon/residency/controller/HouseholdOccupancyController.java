package com.project.bluemoon.residency.controller;

import com.project.bluemoon.residency.dto.request.LeaveOccupancyRequest;
import com.project.bluemoon.residency.dto.request.MoveInRequest;
import com.project.bluemoon.residency.dto.request.TransferOccupancyRequest;
import com.project.bluemoon.residency.dto.response.OccupancyChangePageResponse;
import com.project.bluemoon.residency.dto.response.OccupancyChangeResponse;
import com.project.bluemoon.residency.dto.response.OccupancyPageResponse;
import com.project.bluemoon.residency.dto.response.OccupancyResponse;
import com.project.bluemoon.residency.service.HouseholdOccupancyService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/households/{householdId}")
public class HouseholdOccupancyController {
    private final HouseholdOccupancyService service;

    public HouseholdOccupancyController(HouseholdOccupancyService service) {
        this.service = service;
    }

    @PostMapping("/occupancies")
    public ResponseEntity<OccupancyResponse> moveIn(@PathVariable long householdId,
                                                     @Valid @RequestBody MoveInRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.moveIn(householdId, request));
    }

    @PostMapping("/occupancies/transfer")
    public ResponseEntity<OccupancyResponse> transfer(@PathVariable long householdId,
                                                       @Valid @RequestBody TransferOccupancyRequest request) {
        return ResponseEntity.ok(service.transfer(householdId, request));
    }

    @PostMapping("/occupancies/{occupancyId}/leave")
    public ResponseEntity<OccupancyResponse> leave(@PathVariable long householdId,
                                                    @PathVariable long occupancyId,
                                                    @Valid @RequestBody LeaveOccupancyRequest request) {
        return ResponseEntity.ok(service.leave(householdId, occupancyId, request));
    }

    @GetMapping("/occupancies")
    public ResponseEntity<OccupancyPageResponse> list(@PathVariable long householdId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveOn,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(service.listForHousehold(householdId, effectiveOn, page, size));
    }

    @GetMapping("/occupancy-changes")
    public ResponseEntity<OccupancyChangePageResponse> changes(@PathVariable long householdId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(service.listChanges(householdId, page, size));
    }

    @PostMapping("/occupancy-changes/{changeId}/cancel")
    public ResponseEntity<OccupancyChangeResponse> cancel(@PathVariable long householdId,
                                                            @PathVariable long changeId) {
        return ResponseEntity.ok(service.cancel(householdId, changeId));
    }
}
