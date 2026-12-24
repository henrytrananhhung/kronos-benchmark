package com.kronos.benchmark.mock.common.mapper;

import com.kronos.benchmark.mock.common.exception.ApiException;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.mapstruct.Named;

/** The business APIs use dollars; the application calculates in cents. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Money {

    @Named("toMinor")
    public static long toMinor(BigDecimal dollars) {
        try {
            return dollars.movePointRight(2).longValueExact();
        } catch (ArithmeticException e) {
            throw ApiException.badRequest("Amounts have at most two decimals");
        }
    }

    @Named("fromMinor")
    public static BigDecimal fromMinor(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }
}
