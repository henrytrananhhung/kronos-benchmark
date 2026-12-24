package com.kronos.benchmark.mock.parking.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** A seed format that differs from the standard on purpose. The access token has no "Bearer" in front of it. */
public record CustomSeedResponse(Instant loginValidUntil, Window window, List<Slot> slots, List<Account> accounts) {

    public record Window(@JsonProperty("isOpen") boolean open, LocalDate day, BigDecimal fee) {
    }

    public record Slot(int ref, int label) {
    }

    public record Account(long id, @JsonProperty("car_id") long vehicleId, String accessToken, BigDecimal balance) {
    }
}
