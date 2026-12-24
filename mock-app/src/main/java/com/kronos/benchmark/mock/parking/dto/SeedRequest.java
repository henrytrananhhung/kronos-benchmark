package com.kronos.benchmark.mock.parking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** Standard seed format. */
public record SeedRequest(
        @NotBlank String runId,
        @NotNull @Pattern(regexp = "[a-z0-9][a-z0-9-]{5,62}") String batchId,
        int offset,
        int count,
        int totalUsers,
        @NotNull BigDecimal initialBalance,
        @NotBlank String currency,
        int requiredSpaces,
        @NotNull OffsetDateTime credentialsValidUntil) {
}
