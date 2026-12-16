package com.kronos.benchmark.mock.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Standard seed format. */
public record SeedResponse(
        String batchId, Instant credentialsExpireAt, Booking booking, List<Space> spaces, List<User> users) {

    public record Booking(boolean open, LocalDate date, BigDecimal price) {
    }

    public record Space(int spaceId, int number) {
    }

    public record User(String userId, Map<String, String> headers, Data data) {
    }

    public record Data(long vehicleId, BigDecimal initialBalance) {
    }
}
