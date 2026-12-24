package com.kronos.benchmark.mock.parking.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record CleanupRequest(@NotNull @Pattern(regexp = "[a-z0-9][a-z0-9-]{5,62}") String batchId) {
}
