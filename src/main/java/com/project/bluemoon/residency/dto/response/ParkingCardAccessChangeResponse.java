package com.project.bluemoon.residency.dto.response;

import java.time.Instant;

public record ParkingCardAccessChangeResponse(
        Long changeId, boolean suspended, Long actorAccountId, Instant recordedAt, String reason) {}
