package com.project.bluemoon.residency.api;

public record ParkingCardRequestedEvent(long cardId, long householdId, String vehicleType, String licensePlate) {}
