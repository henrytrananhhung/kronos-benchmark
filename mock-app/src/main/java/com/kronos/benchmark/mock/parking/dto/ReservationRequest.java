package com.kronos.benchmark.mock.parking.dto;

import jakarta.validation.constraints.NotNull;

public record ReservationRequest(@NotNull Long vehicleId, @NotNull Integer spaceId) {
}
