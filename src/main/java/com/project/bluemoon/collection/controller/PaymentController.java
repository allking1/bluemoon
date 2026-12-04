package com.project.bluemoon.collection.controller;

import com.project.bluemoon.collection.dto.request.RecordPaymentRequest;
import com.project.bluemoon.collection.dto.request.VoidPaymentRequest;
import com.project.bluemoon.collection.dto.response.PaymentResponse;
import com.project.bluemoon.collection.dto.response.PaymentSummaryResponse;
import com.project.bluemoon.collection.entity.PaymentMethod;
import com.project.bluemoon.collection.entity.PaymentStatus;
import com.project.bluemoon.collection.service.PaymentService;
import com.project.bluemoon.shared.api.PageResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Instant;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {
    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<PaymentResponse> recordPayment(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody RecordPaymentRequest request) {
        PaymentService.RecordOutcome outcome = service.recordPayment(idempotencyKey, request);
        if (outcome.created()) {
            return ResponseEntity
                    .created(URI.create("/api/v1/payments/" + outcome.payment().id()))
                    .body(outcome.payment());
        }
        return ResponseEntity.ok(outcome.payment());
    }

    @PostMapping("/{paymentId}/void")
    public ResponseEntity<PaymentResponse> voidPayment(
            @PathVariable long paymentId,
            @Valid @RequestBody VoidPaymentRequest request) {
        return ResponseEntity.ok(service.voidPayment(paymentId, request));
    }

    @GetMapping
    public ResponseEntity<PageResponse<PaymentSummaryResponse>> search(
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) PaymentMethod paymentMethod,
            @RequestParam(required = false) Long payerPersonId,
            @RequestParam(required = false) Instant receivedFrom,
            @RequestParam(required = false) Instant receivedTo,
            @RequestParam(required = false) String paymentNumber,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(service.search(
                status, paymentMethod, payerPersonId, receivedFrom, receivedTo, paymentNumber, page, size));
    }

    @GetMapping("/{paymentId}")
    public ResponseEntity<PaymentResponse> get(@PathVariable long paymentId) {
        return ResponseEntity.ok(service.get(paymentId));
    }
}