package com.kronos.benchmark.core.model.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.validator.ContractSchema;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/** How a mix and planned counts are written to and read from the files that portal and worker share. */
class MixFilesTest {

    /** What the worker does with the request file of the portal: the schema, the options, and then the plan. */
    private static List<Workload> plan(String mix) {
        JsonNode request = JsonMappers.standard().readTree(
                "{\"preset\":\"custom\",\"options\":{\"shape\":\"SUSTAINED\",\"mix\":" + mix + "}}");
        // The rest of this request is left out on purpose, and its findings do not matter here.
        ContractSchema.RUN_REQUEST.validate(request).stream()
                .filter(issue -> issue.location().startsWith("/options")).findFirst().ifPresent(issue -> {
                    throw new IllegalArgumentException(issue.location() + ": " + issue.message());
                });
        return Workloads.of(Preset.CUSTOM,
                JsonMappers.standard().treeToValue(request.path("options"), RunOptions.class));
    }

    @Test
    @DisplayName("mix and counts are written as objects with the three names, in the order reserve, spaces, deposit")
    void written() {
        assertThat(JsonMappers.standard().writeValueAsString(Workloads.trial())).isEqualTo(
                "{\"id\":\"trial\",\"type\":\"SUSTAINED\",\"users\":50,\"spaces\":80,\"ratePerSecond\":20,"
                        + "\"durationSeconds\":15,\"warmUpSeconds\":3,\"warmUpRatePerSecond\":10,"
                        + "\"preAllocatedVUs\":20,\"maxVUs\":40,\"mix\":{\"reserve\":70,\"spaces\":20,\"deposit\":10}}");
        assertThat(JsonMappers.standard().writeValueAsString(Workload.race(1_000))).isEqualTo(
                "{\"id\":\"race\",\"type\":\"RACE\",\"users\":1000,\"spaces\":80,\"warmUpSeconds\":20,"
                        + "\"preAllocatedVUs\":1000,\"maxVUs\":1000,\"mix\":{\"reserve\":100,\"spaces\":0,\"deposit\":0}}");
        assertThat(JsonMappers.standard().writeValueAsString(Workloads.trial().planned()))
                .isEqualTo("{\"reserve\":210,\"spaces\":60,\"deposit\":30}");
    }

    @Test
    @DisplayName("the order of the names in a request changes nothing: not the group, and not what is written")
    void order() {
        Workload usual = plan("{\"reserve\":50,\"spaces\":30,\"deposit\":20}").getFirst();
        Workload other = plan("{\"deposit\":20,\"spaces\":30,\"reserve\":50}").getFirst();

        assertThat(other).isEqualTo(usual);
        assertThat(other.mix().group()).isEqualTo(usual.mix().group());
        assertThat(JsonMappers.standard().writeValueAsString(other))
                .isEqualTo(JsonMappers.standard().writeValueAsString(usual));
        assertThat(JsonMappers.standard().writeValueAsString(other.planned()))
                .isEqualTo("{\"reserve\":150,\"spaces\":90,\"deposit\":60}");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{}",
        "{\"reserve\":70,\"spaces\":30}",
        "{\"reserve\":70,\"spaces\":20,\"deposit\":10,\"refund\":0}",
        "{\"reserve\":70,\"spaces\":20,\"refund\":10}",
        "{\"RESERVE\":70,\"spaces\":20,\"deposit\":10}",
        "{\"reserve\":110,\"spaces\":0,\"deposit\":-10}",
        "{\"reserve\":70,\"spaces\":20,\"deposit\":9}",
        "{\"reserve\":70,\"spaces\":20,\"deposit\":20}",
        "{\"reserve\":70.5,\"spaces\":20,\"deposit\":10}",
        "{\"reserve\":70.5,\"spaces\":19.5,\"deposit\":10}",
        "{\"reserve\":70,\"spaces\":20,\"deposit\":\"10\"}",
        "{\"reserve\":70,\"spaces\":20,\"deposit\":null}",
        "{\"reserve\":70,\"spaces\":20,\"deposit\":true}",
        "[70,20,10]",
        "\"70,20,10\""
    })
    @DisplayName("the worker refuses a request with a missing, unknown, negative, fractional or otherwise wrong share")
    void refused(String mix) {
        assertThatThrownBy(() -> plan(mix)).isInstanceOf(RuntimeException.class);
    }
}
