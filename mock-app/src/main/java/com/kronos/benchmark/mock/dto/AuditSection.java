package com.kronos.benchmark.mock.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum AuditSection {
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
