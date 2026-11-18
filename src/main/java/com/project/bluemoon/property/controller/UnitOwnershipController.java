package com.project.bluemoon.property.controller;

import com.project.bluemoon.property.dto.request.AssignBillingResponsibilityRequest;
import com.project.bluemoon.property.dto.request.ClosePeriodRequest;
import com.project.bluemoon.property.dto.request.RecordOwnershipRequest;
import com.project.bluemoon.property.dto.request.TransferOwnershipRequest;
import com.project.bluemoon.property.dto.response.BillingResponsibilityResponse;
import com.project.bluemoon.property.dto.response.UnitOwnershipResponse;
import com.project.bluemoon.property.service.UnitOwnershipService;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/units/{unitId}")
public class UnitOwnershipController {
    private final UnitOwnershipService service;

    public UnitOwnershipController(UnitOwnershipService service) {
        this.service = service;
    }

    @PostMapping("/ownerships")
    public ResponseEntity<UnitOwnershipResponse> recordOwnership(
            @PathVariable long unitId,
            @Valid @RequestBody RecordOwnershipRequest request) {
        UnitOwnershipResponse response = service.recordOwnership(unitId, request);
        return ResponseEntity
                .created(URI.create("/api/v1/units/" + unitId + "/ownerships/" + response.id()))
                .body(response);
    }

    @GetMapping("/ownerships")
    public ResponseEntity<List<UnitOwnershipResponse>> listOwnerships(
            @PathVariable long unitId,
            @RequestParam(required = false) LocalDate effectiveOn) {
        return ResponseEntity.ok(service.listOwnerships(unitId, effectiveOn));
    }

    @GetMapping("/ownerships/{ownershipId}")
    public ResponseEntity<UnitOwnershipResponse> getOwnership(
            @PathVariable long unitId,
            @PathVariable long ownershipId) {
        return ResponseEntity.ok(service.getOwnership(unitId, ownershipId));
    }

    @PostMapping("/ownerships/{ownershipId}/close")
    public ResponseEntity<UnitOwnershipResponse> closeOwnership(
            @PathVariable long unitId,
            @PathVariable long ownershipId,
            @Valid @RequestBody ClosePeriodRequest request) {
        return ResponseEntity.ok(service.closeOwnership(unitId, ownershipId, request));
    }

    @PostMapping("/ownerships/transfer")
    public ResponseEntity<List<UnitOwnershipResponse>> transferOwnership(
            @PathVariable long unitId,
            @Valid @RequestBody TransferOwnershipRequest request) {
        return ResponseEntity.ok(service.transferOwnership(unitId, request));
    }

    @PostMapping("/billing-responsibilities")
    public ResponseEntity<BillingResponsibilityResponse> assignBillingResponsibility(
            @PathVariable long unitId,
            @Valid @RequestBody AssignBillingResponsibilityRequest request) {
        BillingResponsibilityResponse response =
                service.assignBillingResponsibility(unitId, request);
        return ResponseEntity
                .created(URI.create("/api/v1/units/" + unitId
                        + "/billing-responsibilities/" + response.id()))
                .body(response);
    }

    @GetMapping("/billing-responsibilities")
    public ResponseEntity<List<BillingResponsibilityResponse>> listBillingResponsibilities(
            @PathVariable long unitId,
            @RequestParam(required = false) LocalDate effectiveOn) {
        return ResponseEntity.ok(service.listBillingResponsibilities(unitId, effectiveOn));
    }

    @GetMapping("/billing-responsibilities/{responsibilityId}")
    public ResponseEntity<BillingResponsibilityResponse> getBillingResponsibility(
            @PathVariable long unitId,
            @PathVariable long responsibilityId) {
        return ResponseEntity.ok(service.getBillingResponsibility(unitId, responsibilityId));
    }

    @PostMapping("/billing-responsibilities/{responsibilityId}/close")
    public ResponseEntity<BillingResponsibilityResponse> closeBillingResponsibility(
            @PathVariable long unitId,
            @PathVariable long responsibilityId,
            @Valid @RequestBody ClosePeriodRequest request) {
        return ResponseEntity.ok(
                service.closeBillingResponsibility(unitId, responsibilityId, request));
    }
}
