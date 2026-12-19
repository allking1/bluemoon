package com.project.bluemoon.residency.dto.response;

import com.project.bluemoon.residency.entity.ParkingCardStatus;
import com.project.bluemoon.residency.entity.ParkingVehicleType;
import java.time.Instant;
import java.time.LocalDate;

public record ParkingCardResponse(
        Long cardId,
        Long householdId,
        Long requestedByPersonId,
        Long requestedByAccountId,
        ParkingVehicleType vehicleType,
        String licensePlate,
        String vehicleDescription,
        String cardNumber,
        ParkingCardStatus status,
        LocalDate validFrom,
        LocalDate validTo,
        Instant requestedAt,
        Long reviewedByAccountId,
        Instant reviewedAt,
        String reviewReason,
        Long revokedByAccountId,
        Instant revokedAt,
        String revokeReason,
        Long version) {}
