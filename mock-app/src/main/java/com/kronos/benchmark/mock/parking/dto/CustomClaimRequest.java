package com.kronos.benchmark.mock.parking.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/** The space is in the path of this API. */
public record CustomClaimRequest(@NotNull @Valid Car car, @NotNull LocalDate day, @AssertTrue boolean confirmed) {

    public record Car(@NotNull Long id) {
    }
}
