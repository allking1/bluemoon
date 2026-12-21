package com.project.bluemoon.billing.controller;

import com.project.bluemoon.billing.service.ParkingFeeAccessService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/parking-cards/{cardId}")
public class ParkingFeeAccessController {
    private final ParkingFeeAccessService access;

    public ParkingFeeAccessController(ParkingFeeAccessService access) {
        this.access = access;
    }

    @PostMapping("/suspend")
    public ResponseEntity<Void> suspend(@PathVariable long cardId, @Valid @RequestBody AccessChangeRequest request) {
        access.suspend(cardId, request.reason());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/resume")
    public ResponseEntity<Void> resume(@PathVariable long cardId, @Valid @RequestBody AccessChangeRequest request) {
        access.resume(cardId, request.reason());
        return ResponseEntity.noContent().build();
    }

    public record AccessChangeRequest(@NotBlank @Size(max = 255) String reason) {}
}
