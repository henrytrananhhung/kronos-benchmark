package com.kronos.benchmark.core.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.InvalidConfigurationException;
import com.kronos.benchmark.core.exception.SeedResponseException;
import com.kronos.benchmark.core.model.configuration.MoneySettings;
import com.kronos.benchmark.core.model.configuration.MoneySettings.Unit;
import com.kronos.benchmark.core.model.run.Preset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class OfficialPriceTest {

    @ParameterizedTest
    @EnumSource(value = Preset.class, names = {"RACE", "SUSTAINED", "FULL"})
    @DisplayName("every official preset accepts only USD 10")
    void official(Preset preset) {
        assertThatCode(() -> OfficialPrice.check(preset, 1_000)).doesNotThrowAnyException();
        for (long wrong : new long[] {10, 999, 1_001, 10_000}) {
            assertThatThrownBy(() -> OfficialPrice.check(preset, wrong)).isInstanceOf(SeedResponseException.class)
                    .hasMessageContaining("USD 10.00").hasMessageContaining(wrong + " minor units");
        }
        assertThatCode(() -> OfficialPrice.check(preset, new MoneySettings("USD", 2, Unit.MINOR)))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> OfficialPrice.check(preset, new MoneySettings("TWD", 0, Unit.MAJOR)))
                .isInstanceOfSatisfying(InvalidConfigurationException.class, e ->
                        assertThat(e.issues()).extracting("location")
                        .containsExactly("/money/currency", "/money/decimals"));
    }

    @Test
    @DisplayName("a trial and a custom benchmark may use any price and currency")
    void trial() {
        for (Preset preset : new Preset[] {Preset.TRIAL, Preset.CUSTOM}) {
            assertThatCode(() -> {
                OfficialPrice.check(preset, 1);
                OfficialPrice.check(preset, new MoneySettings("TWD", 0, Unit.MAJOR));
            }).doesNotThrowAnyException();
        }
    }
}
