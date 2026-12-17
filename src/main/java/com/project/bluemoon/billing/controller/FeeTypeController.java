package com.project.bluemoon.billing.controller;

import com.project.bluemoon.billing.dto.request.CloseFeeRateRequest;
import com.project.bluemoon.billing.dto.request.CreateFeeRateRequest;
import com.project.bluemoon.billing.dto.request.CreateFeeTypeRequest;
import com.project.bluemoon.billing.dto.request.UpdateFeeTypeRequest;
import com.project.bluemoon.billing.dto.response.FeeRateResponse;
import com.project.bluemoon.billing.dto.response.FeeTypeResponse;
import com.project.bluemoon.billing.entity.CalculationMethod;
import com.project.bluemoon.billing.service.FeePolicyService;
import com.project.bluemoon.property.api.UnitType;
import com.project.bluemoon.shared.api.PageResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/fee-types")
public class FeeTypeController {
    private final FeePolicyService service;

    public FeeTypeController(FeePolicyService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<FeeTypeResponse> createFeeType(
            @Valid @RequestBody CreateFeeTypeRequest request) {
        FeeTypeResponse response = service.createFeeType(request);
        return ResponseEntity
                .created(URI.create("/api/v1/fee-types/" + response.id()))
                .body(response);
    }

    @GetMapping
    public ResponseEntity<PageResponse<FeeTypeResponse>> listFeeTypes(
            @RequestParam(required = false) String feeCode,
            @RequestParam(required = false) CalculationMethod calculationMethod,
            @RequestParam(required = false) Boolean mandatory,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(
                service.listFeeTypes(feeCode, calculationMethod, mandatory, active, page, size));
    }

    @GetMapping("/{feeTypeId}")
    public ResponseEntity<FeeTypeResponse> getFeeType(@PathVariable long feeTypeId) {
        return ResponseEntity.ok(service.getFeeType(feeTypeId));
    }

    @PutMapping("/{feeTypeId}")
    public ResponseEntity<FeeTypeResponse> updateFeeType(
            @PathVariable long feeTypeId,
            @Valid @RequestBody UpdateFeeTypeRequest request) {
        return ResponseEntity.ok(service.updateFeeType(feeTypeId, request));
    }

    @PostMapping("/{feeTypeId}/rates")
    public ResponseEntity<FeeRateResponse> createFeeRate(
            @PathVariable long feeTypeId,
            @Valid @RequestBody CreateFeeRateRequest request) {
        FeeRateResponse response = service.createFeeRate(feeTypeId, request);
        return ResponseEntity
                .created(URI.create("/api/v1/fee-types/" + feeTypeId + "/rates/" + response.id()))
                .body(response);
    }

    @GetMapping("/{feeTypeId}/rates")
    public ResponseEntity<List<FeeRateResponse>> listFeeRates(
            @PathVariable long feeTypeId,
            @RequestParam(required = false) UnitType unitType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveOn) {
        return ResponseEntity.ok(service.listFeeRates(feeTypeId, unitType, effectiveOn));
    }

    @PostMapping("/{feeTypeId}/rates/{feeRateId}/close")
    public ResponseEntity<FeeRateResponse> closeFeeRate(
            @PathVariable long feeTypeId,
            @PathVariable long feeRateId,
            @Valid @RequestBody CloseFeeRateRequest request) {
        return ResponseEntity.ok(service.closeFeeRate(feeTypeId, feeRateId, request));
    }
}