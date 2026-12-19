package com.project.bluemoon.residency.dto.request;

import com.project.bluemoon.residency.entity.ParkingVehicleType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Locale;

public final class ParkingCardRequests {
    private ParkingCardRequests() {}

    public record Submit(
            @NotNull ParkingVehicleType vehicleType,
            @NotBlank @Size(max = 32) String licensePlate,
            @Size(max = 200) String vehicleDescription) {
        public Submit {
            licensePlate = normalizeIdentifier(licensePlate);
        }
    }

    public record Issue(
            @NotNull ParkingVehicleType vehicleType,
            @NotBlank @Size(max = 32) String licensePlate,
            @Size(max = 200) String vehicleDescription,
            @NotBlank @Size(max = 40) String cardNumber,
            LocalDate validFrom) {
        public Issue {
            licensePlate = normalizeIdentifier(licensePlate);
            cardNumber = normalizeIdentifier(cardNumber);
        }
    }

    public record Approve(
            @NotBlank @Size(max = 40) String cardNumber,
            LocalDate validFrom,
            @Size(max = 255) String reviewReason) {
        public Approve {
            cardNumber = normalizeIdentifier(cardNumber);
        }
    }

    public record Reject(@NotBlank @Size(max = 255) String reason) {}

    public record Revoke(LocalDate validTo, @NotBlank @Size(max = 255) String reason) {}

    private static String normalizeIdentifier(String value) {
        return value == null ? null : value.trim().toUpperCase(Locale.ROOT);
    }
}
