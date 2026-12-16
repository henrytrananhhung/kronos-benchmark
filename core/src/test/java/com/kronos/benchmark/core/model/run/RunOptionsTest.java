package com.kronos.benchmark.core.model.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.InvalidOptionsException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RunOptionsTest {

    private static void refused(Preset preset, RunOptions options) {
        assertThatThrownBy(() -> options.check(preset)).isInstanceOf(InvalidOptionsException.class);
    }

    @Test
    @DisplayName("only a trial may change the load")
    void presets() {
        for (RunOptions options : List.of(new RunOptions(5, null, null, null, null, null),
                new RunOptions(null, 5, null, null, null, null), new RunOptions(null, null, 5, null, null, null),
                new RunOptions(null, null, null, 5, null, null))) {
            assertThatCode(() -> options.check(Preset.TRIAL)).doesNotThrowAnyException();
            List.of(Preset.RACE, Preset.SUSTAINED, Preset.FULL).forEach(preset -> refused(preset, options));
        }
        RunOptions capacity = new RunOptions(null, null, null, null, 5_000, BigDecimal.TEN);
        assertThatCode(() -> capacity.check(Preset.FULL)).doesNotThrowAnyException();
        refused(Preset.RACE, capacity);
    }

    @Test
    @DisplayName("impossible values are refused")
    void values() {
        refused(Preset.TRIAL, new RunOptions(0, null, null, null, null, null));
        refused(Preset.TRIAL, new RunOptions(null, null, null, 6, 5, null));
        refused(Preset.FULL, new RunOptions(null, null, null, null, null, BigDecimal.ZERO));
    }

    @Test
    @DisplayName("only generated run IDs are valid, because they become folder names")
    void runIds() {
        assertThat(RunIds.isValid(RunIds.create(Instant.now()))).isTrue();
        assertThat(List.of("", "..", "../x", "20261216-101500-a1b2c3/..", "20261216-101500-A1B2C3", "20261216-101500-a1b2c3\n"))
                .noneMatch(RunIds::isValid);
    }

    @Test
    @DisplayName("a stored key never shows itself as text")
    void storedKey() {
        assertThat(new StoredKey("http://a", "secret").toString()).doesNotContain("secret");
    }

    @Test
    @DisplayName("run IDs and preset names can be read back")
    void namesAndTimes() {
        Instant time = Instant.parse("2026-12-16T10:15:00Z");

        assertThat(RunIds.time(RunIds.create(time))).isEqualTo(time);
        assertThat(Preset.of("trial")).isEqualTo(Preset.TRIAL);
    }
}
