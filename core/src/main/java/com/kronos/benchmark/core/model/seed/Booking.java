package com.kronos.benchmark.core.model.seed;

import java.time.LocalDate;

public record Booking(boolean open, LocalDate date, long priceMinor) {
}
