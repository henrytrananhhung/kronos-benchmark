package com.kronos.benchmark.mock.mapper;

import com.kronos.benchmark.mock.exception.ApiException;
import java.math.BigDecimal;

/** The business APIs use dollars; the application calculates in cents. */
public final class Money {

    private Money() {
    }

    public static long toMinor(BigDecimal dollars) {
        try {
            return dollars.movePointRight(2).longValueExact();
        } catch (ArithmeticException e) {
            throw ApiException.badRequest("Amounts have at most two decimals");
        }
    }

    public static BigDecimal fromMinor(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }
}
