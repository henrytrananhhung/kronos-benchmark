package com.kronos.benchmark.core.money;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.MoneyException;
import com.kronos.benchmark.core.model.configuration.MoneySettings;
import com.kronos.benchmark.core.model.configuration.MoneySettings.Unit;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MoneyConverterTest {

    private final MoneyConverter dollars = new MoneyConverter(new MoneySettings("USD", 2, Unit.MAJOR));

    @ParameterizedTest
    @CsvSource({"10, 1000", "0.1, 10", "10.00, 1000", "1E+2, 10000", "0, 0", "0.29, 29"})
    void convertsMajorUnitsExactly(BigDecimal amount, long minor) {
        assertThat(dollars.toMinor(amount)).isEqualTo(minor);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.001", "10.999", "99999999999999999999"})
    void refusesAmountsThatWouldNeedRounding(BigDecimal amount) {
        assertThatThrownBy(() -> dollars.toMinor(amount)).isInstanceOf(MoneyException.class);
    }

    @ParameterizedTest
    @CsvSource({"2500, 25, 25.00", "2550, 25.5, 25.50", "10000, 100, 100.00", "5, 0.05, 0.05"})
    void writesAmountsForRequests(long minor, String number, String text) {
        assertThat(dollars.fromMinor(minor)).hasToString(number);
        assertThat(dollars.toText(minor)).isEqualTo(text);
    }

    @Test
    void supportsMinorUnitsAndCurrenciesWithoutDecimals() {
        MoneyConverter cents = new MoneyConverter(new MoneySettings("USD", 2, Unit.MINOR));
        MoneyConverter dong = new MoneyConverter(new MoneySettings("VND", 0, Unit.MAJOR));

        assertThat(cents.toMinor(new BigDecimal("1000"))).isEqualTo(1000);
        assertThat(cents.fromMinor(1000)).hasToString("1000");
        assertThat(dong.toMinor(new BigDecimal("250000"))).isEqualTo(250000);
        assertThat(dong.toText(250000)).isEqualTo("250000");
        assertThatThrownBy(() -> cents.toMinor(new BigDecimal("10.5"))).isInstanceOf(MoneyException.class);
    }
}
