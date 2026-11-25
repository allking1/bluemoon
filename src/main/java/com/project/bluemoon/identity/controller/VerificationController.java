package com.project.bluemoon.identity.controller;

import com.project.bluemoon.identity.dto.request.VerificationReviewRequest;
import com.project.bluemoon.identity.dto.request.VerificationSubmitRequest;
import com.project.bluemoon.identity.dto.response.VerificationRequestResponse;
import com.project.bluemoon.identity.service.VerificationService;
import com.project.bluemoon.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/verification-requests")
public class VerificationController {

    private final VerificationService verificationService;

    public VerificationController(VerificationService verificationService) {
        this.verificationService = verificationService;
    }

    @PostMapping
    public ResponseEntity<VerificationRequestResponse> submitRequest(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody VerificationSubmitRequest request) {
        VerificationRequestResponse response = verificationService.submitRequest(principal.getId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/my")
    public ResponseEntity<List<VerificationRequestResponse>> getMyRequests(
            @AuthenticationPrincipal UserPrincipal principal) {
        List<VerificationRequestResponse> requests = verificationService.getMyRequests(principal.getId());
        return ResponseEntity.ok(requests);
    }

    @GetMapping("/pending")
    public ResponseEntity<Page<VerificationRequestResponse>> getPendingRequests(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 100));
        Page<VerificationRequestResponse> requests = verificationService.getPendingRequests(pageable);
        return ResponseEntity.ok(requests);
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<VerificationRequestResponse> approve(
            @PathVariable Long id,
            @Valid @RequestBody VerificationReviewRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        VerificationRequestResponse response = verificationService.approve(id, request, principal.getId());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<VerificationRequestResponse> reject(
            @PathVariable Long id,
            @Valid @RequestBody VerificationReviewRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        VerificationRequestResponse response = verificationService.reject(id, request, principal.getId());
        return ResponseEntity.ok(response);
    }
}
