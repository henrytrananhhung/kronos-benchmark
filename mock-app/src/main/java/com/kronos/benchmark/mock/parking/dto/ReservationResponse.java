package com.kronos.benchmark.mock.parking.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ReservationResponse(String reservationId, int spaceId, long vehicleId, LocalDate date, BigDecimal price) {
}
