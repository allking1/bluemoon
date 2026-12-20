package com.project.bluemoon.collection.controller;

import com.project.bluemoon.collection.dto.request.ApprovePaymentRequestRequest;
import com.project.bluemoon.collection.dto.request.CreateCampaignPaymentRequestRequest;
import com.project.bluemoon.collection.dto.request.RejectPaymentRequestRequest;
import com.project.bluemoon.collection.dto.request.SubmitPaymentRequestRequest;
import com.project.bluemoon.collection.dto.response.PaymentRequestResponse;
import com.project.bluemoon.collection.entity.PaymentRequestStatus;
import com.project.bluemoon.collection.service.PaymentRequestService;
import com.project.bluemoon.shared.api.PageResponse;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payment-requests")
public class PaymentRequestController {
    private final PaymentRequestService service;

    public PaymentRequestController(PaymentRequestService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<PageResponse<PaymentRequestResponse>> search(
            @RequestParam(required = false) PaymentRequestStatus status,
            @RequestParam(required = false) String referenceCode,
            @RequestParam(required = false) Long payerPersonId,
            @RequestParam(required = false) Long campaignId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(service.search(status, referenceCode, payerPersonId, campaignId, page, size));
    }

    @GetMapping("/my")
    public ResponseEntity<PageResponse<PaymentRequestResponse>> searchMine(
            @RequestParam(required = false) PaymentRequestStatus status,
            @RequestParam(required = false) Long campaignId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(service.searchMine(status, campaignId, page, size));
    }

    @GetMapping("/by-invoice/{invoiceId}")
    public ResponseEntity<PaymentRequestResponse> getLatestForInvoice(
            @PathVariable long invoiceId) {
        return service.getLatestForInvoice(invoiceId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/by-invoice/{invoiceId}")
    public ResponseEntity<PaymentRequestResponse> getOrCreateForInvoice(
            @PathVariable long invoiceId) {
        return ResponseEntity.ok(service.getOrCreateForInvoice(invoiceId));
    }

    @PostMapping("/by-campaign/{campaignId}")
    public ResponseEntity<PaymentRequestResponse> createForCampaign(
            @PathVariable long campaignId,
            @Valid @RequestBody CreateCampaignPaymentRequestRequest request) {
        PaymentRequestResponse response = service.createForCampaign(campaignId, request);
        return ResponseEntity
                .created(URI.create("/api/v1/payment-requests/" + response.id()))
                .body(response);
    }

    @GetMapping("/{requestId}")
    public ResponseEntity<PaymentRequestResponse> get(@PathVariable long requestId) {
        return ResponseEntity.ok(service.get(requestId));
    }

    @PostMapping("/{requestId}/submit")
    public ResponseEntity<PaymentRequestResponse> submit(
            @PathVariable long requestId,
            @Valid @RequestBody(required = false) SubmitPaymentRequestRequest request) {
        return ResponseEntity.ok(service.submit(requestId, request));
    }

    @PostMapping("/{requestId}/cancel")
    public ResponseEntity<PaymentRequestResponse> cancel(@PathVariable long requestId) {
        return ResponseEntity.ok(service.cancel(requestId));
    }

    @PostMapping("/{requestId}/approve")
    public ResponseEntity<PaymentRequestResponse> approve(
            @PathVariable long requestId,
            @Valid @RequestBody(required = false) ApprovePaymentRequestRequest request) {
        return ResponseEntity.ok(service.approve(requestId, request));
    }

    @PostMapping("/{requestId}/reject")
    public ResponseEntity<PaymentRequestResponse> reject(
            @PathVariable long requestId,
            @Valid @RequestBody RejectPaymentRequestRequest request) {
        return ResponseEntity.ok(service.reject(requestId, request));
    }
}
