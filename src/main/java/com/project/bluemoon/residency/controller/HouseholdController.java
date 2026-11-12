package com.project.bluemoon.residency.controller;

import com.project.bluemoon.residency.dto.request.AddHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.CreateHouseholdRequest;
import com.project.bluemoon.residency.dto.request.CloseHouseholdRequest;
import com.project.bluemoon.residency.dto.request.LeaveHouseholdMemberRequest;
import com.project.bluemoon.residency.dto.request.TransferHouseholdHeadRequest;
import com.project.bluemoon.residency.dto.response.HouseholdMembershipPageResponse;
import com.project.bluemoon.residency.dto.response.HouseholdMembershipResponse;
import com.project.bluemoon.residency.dto.response.HouseholdResponse;
import com.project.bluemoon.residency.service.HouseholdService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/households")
public class HouseholdController {

    private final HouseholdService householdService;

    public HouseholdController(HouseholdService householdService) {
        this.householdService = householdService;
    }

    @PostMapping
    public ResponseEntity<HouseholdResponse> create(@Valid @RequestBody CreateHouseholdRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(householdService.create(request));
    }

    @GetMapping("/{householdId}")
    public ResponseEntity<HouseholdResponse> get(@PathVariable long householdId) {
        return ResponseEntity.ok(householdService.get(householdId));
    }

    @GetMapping("/{householdId}/memberships")
    public ResponseEntity<HouseholdMembershipPageResponse> listMemberships(
            @PathVariable long householdId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(householdService.listMemberships(householdId, page, size));
    }

    @PostMapping("/{householdId}/memberships")
    public ResponseEntity<HouseholdMembershipResponse> addMember(
            @PathVariable long householdId,
            @Valid @RequestBody AddHouseholdMemberRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(householdService.addMember(householdId, request));
    }

    @PostMapping("/{householdId}/memberships/{membershipId}/leave")
    public ResponseEntity<HouseholdMembershipResponse> leaveMember(
            @PathVariable long householdId,
            @PathVariable long membershipId,
            @Valid @RequestBody LeaveHouseholdMemberRequest request) {
        return ResponseEntity.ok(householdService.leaveMember(householdId, membershipId, request));
    }

    @PostMapping("/{householdId}/head-transfers")
    public ResponseEntity<HouseholdResponse> transferHead(
            @PathVariable long householdId,
            @Valid @RequestBody TransferHouseholdHeadRequest request) {
        return ResponseEntity.ok(householdService.transferHead(householdId, request));
    }

    @PostMapping("/{householdId}/close")
    public ResponseEntity<HouseholdResponse> close(
            @PathVariable long householdId,
            @Valid @RequestBody CloseHouseholdRequest request) {
        return ResponseEntity.ok(householdService.close(householdId, request));
    }
}
