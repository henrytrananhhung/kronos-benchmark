package com.kronos.benchmark.mock.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.util.List;

/** One page of facts. */
public record AuditPageResponse(String batchId, AuditRequest.Section section, List<?> items, String nextCursor) {

    public record Reservation(String reservationId, String userId, long vehicleRef, int spaceId, LocalDate date) {
    }

    public record Charge(String chargeId, String userId, String reservationId, long amountMinor) {
    }

    /** Amounts are left out when the application cannot report them. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Account(String userId, long vehicleRef, Long openingMinor, Integer depositCount, Long depositMinor,
            Long chargedMinor, Long closingMinor) {
    }
}
