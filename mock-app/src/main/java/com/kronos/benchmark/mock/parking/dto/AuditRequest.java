package com.kronos.benchmark.mock.parking.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record AuditRequest(
        @NotBlank String batchId,
        @NotNull Section section,
        @Pattern(regexp = "\\d{1,9}") String cursor,
        @Min(1) @Max(5000) Integer limit) {

    public enum Section {
        @JsonProperty("status")
        STATUS,
        @JsonProperty("reservations")
        RESERVATIONS,
        @JsonProperty("charges")
        CHARGES,
        @JsonProperty("accounts")
        ACCOUNTS,
        @JsonProperty("operations")
        OPERATIONS
    }
}
