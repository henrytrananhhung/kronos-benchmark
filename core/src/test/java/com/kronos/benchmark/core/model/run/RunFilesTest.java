package com.kronos.benchmark.core.model.run;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RunFilesTest {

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
        assertThat(Preset.of("custom")).isEqualTo(Preset.CUSTOM);
    }
}
