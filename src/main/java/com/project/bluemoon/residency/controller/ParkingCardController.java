package com.project.bluemoon.residency.controller;

import com.project.bluemoon.residency.dto.request.ParkingCardRequests;
import com.project.bluemoon.residency.dto.response.ParkingCardAccessChangeResponse;
import com.project.bluemoon.residency.dto.response.ParkingCardResponse;
import com.project.bluemoon.residency.entity.ParkingCardStatus;
import com.project.bluemoon.residency.entity.ParkingVehicleType;
import com.project.bluemoon.residency.service.ParkingCardService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ParkingCardController {
    private final ParkingCardService cards;

    public ParkingCardController(ParkingCardService cards) {
        this.cards = cards;
    }

    @PostMapping("/parking-cards/requests")
    public ResponseEntity<ParkingCardResponse> submit(@Valid @RequestBody ParkingCardRequests.Submit request) {
        return created(cards.submit(request));
    }

    @GetMapping("/parking-cards/my")
    public ResponseEntity<PageResponse<ParkingCardResponse>> myCards(@RequestParam(defaultValue = "0") int page,
                                                                     @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(cards.myCards(page, size));
    }

    @GetMapping("/parking-cards")
    public ResponseEntity<PageResponse<ParkingCardResponse>> search(
            @RequestParam(required = false) Long householdId, @RequestParam(required = false) ParkingCardStatus status,
            @RequestParam(required = false) ParkingVehicleType vehicleType, @RequestParam(required = false) String licensePlate,
            @RequestParam(required = false) String cardNumber, @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) List<ParkingCardStatus> statuses,
            @RequestParam(required = false) List<ParkingVehicleType> vehicleTypes,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validFromFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validFromTo,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(cards.search(householdId, status, vehicleType, licensePlate, cardNumber, unitId,
                statuses, vehicleTypes, validFromFrom, validFromTo, page, size));
    }

    @GetMapping("/parking-cards/{cardId}")
    public ResponseEntity<ParkingCardResponse> get(@PathVariable long cardId) {
        return ResponseEntity.ok(cards.get(cardId));
    }

    @GetMapping("/parking-cards/{cardId}/access-history")
    public ResponseEntity<PageResponse<ParkingCardAccessChangeResponse>> accessHistory(
            @PathVariable long cardId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(cards.accessHistory(cardId, page, size));
    }

    @PostMapping("/parking-cards/{cardId}/cancel")
    public ResponseEntity<ParkingCardResponse> cancel(@PathVariable long cardId) {
        return ResponseEntity.ok(cards.cancel(cardId));
    }

    @PostMapping("/parking-cards/{cardId}/approve")
    public ResponseEntity<ParkingCardResponse> approve(@PathVariable long cardId,
                                                         @Valid @RequestBody ParkingCardRequests.Approve request) {
        return ResponseEntity.ok(cards.approve(cardId, request));
    }

    @PostMapping("/parking-cards/{cardId}/reject")
    public ResponseEntity<ParkingCardResponse> reject(@PathVariable long cardId,
                                                        @Valid @RequestBody ParkingCardRequests.Reject request) {
        return ResponseEntity.ok(cards.reject(cardId, request));
    }

    @PostMapping("/parking-cards/{cardId}/revoke")
    public ResponseEntity<ParkingCardResponse> revoke(@PathVariable long cardId,
                                                        @Valid @RequestBody ParkingCardRequests.Revoke request) {
        return ResponseEntity.ok(cards.revoke(cardId, request));
    }

    @PostMapping("/households/{householdId}/parking-cards")
    public ResponseEntity<ParkingCardResponse> issue(@PathVariable long householdId,
                                                       @Valid @RequestBody ParkingCardRequests.Issue request) {
        return created(cards.issue(householdId, request));
    }

    private static ResponseEntity<ParkingCardResponse> created(ParkingCardResponse response) {
        return ResponseEntity.created(URI.create("/api/v1/parking-cards/" + response.cardId())).body(response);
    }
}
