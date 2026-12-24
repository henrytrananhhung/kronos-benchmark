package com.kronos.benchmark.mock.parking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Money in whole cents, and the key against repetition in the body. */
public record CustomTopUpRequest(@NotBlank @Size(max = 100) String requestId, @Positive long cents, String note) {
}
