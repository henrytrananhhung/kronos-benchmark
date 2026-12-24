package com.kronos.benchmark.mock.parking.dto;

import java.math.BigDecimal;

public record DepositResponse(String depositId, BigDecimal amount, BigDecimal balance) {
}
