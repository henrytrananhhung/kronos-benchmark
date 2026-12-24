package com.kronos.benchmark.core.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.Examples;
import com.kronos.benchmark.core.model.configuration.ManagementPaths;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.validator.InvalidConfigurationException;
import com.kronos.benchmark.core.validator.ValidationIssue;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ConfigurationReaderTest {

    private final ConfigurationReader reader = new ConfigurationReader();

    @Test
    @DisplayName("without management paths, the standard ones are used")
    void standardPaths() {
        assertThat(Examples.configuration("standard-seed").managementPaths())
                .isEqualTo(new ManagementPaths("/api/seed", "/api/audit", "/api/cleanup"));
    }

    @Test
    @DisplayName("a single management path can be changed")
    void onePath() {
        String json = Examples.text("standard-seed")
                .replaceFirst("\"money\"", "\"managementPaths\": {\"audit\": \"/facts\"}, \"money\"");

        assertThat(reader.read(json).configuration().managementPaths())
                .isEqualTo(new ManagementPaths("/api/seed", "/facts", "/api/cleanup"));
        assertThat(Examples.configuration("custom-seed").managementPaths().cleanup())
                .isEqualTo("/internal/benchmark/reset");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "nothing", "[1,", "{\"a\":1,\"a\":2}", "{} {}"})
    @DisplayName("unfinished text is explained, not thrown")
    void noJson(String text) {
        ConfigurationReader.Checked checked = reader.check(text);

        assertThat(checked.wellFormed()).isFalse();
        assertThat(checked.issues()).isNotEmpty();
        assertThat(checked.document().path("application").path("id").asString("")).isEmpty();
    }

    @Test
    @DisplayName("missing parts make a configuration unfinished, and anything else wrong")
    void unfinished() {
        String standard = Examples.text("standard-seed");

        assertThat(reader.check(standard).unfinished()).isFalse();
        assertThat(reader.check("{}").unfinished()).isTrue();
        assertThat(reader.check(standard.replace("\"unit\"", "\"$schema\"")).unfinished()).isFalse();
        for (String other : List.of("{", "[]", "{\"token\":\"x\"}", "{\"application\":{\"baseUrl\":\"no address\"}}")) {
            assertThat(reader.check(other).unfinished()).as(other).isFalse();
        }
        assertThatThrownBy(() -> reader.read("{}")).isInstanceOf(InvalidConfigurationException.class);
    }

    @Test
    @DisplayName("finished parts are checked completely although others are missing")
    void finishedParts() {
        ConfigurationReader.Checked checked = reader.check(Examples.text("standard-seed")
                .replaceFirst("\"currency\"\\s*:\\s*\"USD\"\\s*,", "")
                .replace("{{space.spaceId}}", "{{space.nothing}}"));

        assertThat(checked.unfinished()).isTrue();
        assertThat(checked.parts().unfinished()).containsExactly("/money");
        assertThat(checked.parts().configuration().operations().get(ParkingBenchmark.DEPOSIT)).isNotNull();
        assertThat(checked.issues()).extracting(ValidationIssue::location)
                .contains("/money", "/operations/reserve/body");
    }

    @Test
    @DisplayName("mistakes in the structure and in the meaning are told apart")
    void structureAndMeaning() {
        ConfigurationReader.Checked structure =
                reader.check(Examples.text("standard-seed").replace("\"specVersion\": \"1\"", "\"token\": \"x\""));
        ConfigurationReader.Checked meaning =
                reader.check(Examples.text("standard-seed").replace("{{space.spaceId}}", "{{space.nothing}}"));

        assertThat(structure.wellFormed()).isFalse();
        assertThat(meaning.wellFormed()).isTrue();
        assertThat(meaning.issues()).anyMatch(issue -> issue.isError());
        assertThat(reader.check(Examples.text("standard-seed")).issues()).isEmpty();
    }
}
