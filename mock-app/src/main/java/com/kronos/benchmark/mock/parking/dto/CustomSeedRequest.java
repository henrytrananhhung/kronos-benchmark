package com.kronos.benchmark.mock.parking.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.OffsetDateTime;

/** A seed format that differs from the standard on purpose. */
public record CustomSeedRequest(
        @NotNull @Pattern(regexp = "[a-z0-9][a-z0-9-]{5,62}") String batch,
        @NotNull Page page,
        @NotNull @Valid Wallet wallet,
        int slots,
        @NotNull OffsetDateTime loginUntil) {

    public record Page(int from, int size, int of) {
    }

    public record Wallet(long openingCents, @NotBlank String currency) {
    }
}
