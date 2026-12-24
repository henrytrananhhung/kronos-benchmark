package com.kronos.benchmark.mock.parking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Standard seed format. Without a login, the users have no headers and the answer has no expiry. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SeedResponse(
        String batchId, Instant credentialsExpireAt, Booking booking, List<Space> spaces, List<User> users) {

    public record Booking(boolean open, LocalDate date, BigDecimal price) {
    }

    public record Space(int spaceId, int number) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record User(String userId, Map<String, String> headers, Data data) {
    }

    public record Data(long vehicleId, BigDecimal initialBalance) {
    }
}
