package com.kronos.benchmark.mock.dto;

import java.math.BigDecimal;

public record AccountResponse(long userId, long vehicleId, BigDecimal balance) {
}
