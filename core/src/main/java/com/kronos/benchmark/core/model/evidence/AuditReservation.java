package com.kronos.benchmark.core.model.evidence;

import java.time.LocalDate;

/** One active reservation. IDs are compared as text. */
public record AuditReservation(
        String reservationId, String userId, String vehicleRef, String spaceId, LocalDate date, String correlationId) {
}
