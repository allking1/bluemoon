package com.project.bluemoon.residency.api;

public record ParkingCardDecisionEvent(long cardId, long requesterAccountId, Decision decision,
                                       String vehicleType, String licensePlate, String cardNumber,
                                       String reason) {
    public enum Decision { APPROVED, REJECTED, REVOKED }
}
