package com.kronos.benchmark.core.money;

import com.kronos.benchmark.core.exception.MoneyException;
import com.kronos.benchmark.core.model.configuration.MoneySettings;
import com.kronos.benchmark.core.model.configuration.MoneySettings.Unit;
import java.math.BigDecimal;

/**
 * Converts between the participant's unit and whole minor units. Kronos calculates only in minor units.
 * A value that does not convert exactly is an error, because rounding would hide wrong charges.
 */
public final class MoneyConverter {

    private final MoneySettings settings;

    public MoneyConverter(MoneySettings settings) {
        this.settings = settings;
    }

    /** Converts an amount in the participant's unit. */
    public long toMinor(BigDecimal amount) {
        BigDecimal minor = settings.unit() == Unit.MAJOR ? amount.movePointRight(settings.decimals()) : amount;
        try {
            return minor.longValueExact();
        } catch (ArithmeticException e) {
            throw new MoneyException("Amount " + amount.toPlainString() + " is not a whole number of "
                    + settings.currency() + " minor units (" + settings.decimals() + " decimals)");
        }
    }

    /** Converts minor units to the participant's unit, without needless zeros: 2500 becomes 25. */
    public BigDecimal fromMinor(long minor) {
        if (settings.unit() == Unit.MINOR) {
            return BigDecimal.valueOf(minor);
        }
        BigDecimal major = BigDecimal.valueOf(minor, settings.decimals()).stripTrailingZeros();
        return major.scale() < 0 ? major.setScale(0) : major;
    }

    /** Major units with all decimals: 2500 becomes "25.00". */
    public String toText(long minor) {
        return BigDecimal.valueOf(minor, settings.decimals()).toPlainString();
    }
}
