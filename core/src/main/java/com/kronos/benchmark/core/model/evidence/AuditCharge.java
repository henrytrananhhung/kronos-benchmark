package com.kronos.benchmark.core.model.evidence;

/** One stored reservation charge. */
public record AuditCharge(String chargeId, String userId, String reservationId, long amountMinor) {
}
