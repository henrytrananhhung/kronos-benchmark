package com.kronos.benchmark.core.model.run;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.TargetState;
import com.kronos.benchmark.core.validator.ContractSchema;
import com.kronos.benchmark.core.validator.ValidationIssue;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Whether a run needs infrastructure evidence, in the files that portal, worker and monitor share (decision 108). */
class EvidenceFilesTest {

    private static final String REQUEST = """
            { "schemaVersion": "1", "runId": "20261223-100000-aaaaaa", "requestedAt": "2026-12-23T10:00:00Z",
              "preset": "sustained", "configuration": {} %s }
            """;

    /** The configuration is left out on purpose; its findings do not matter here. */
    private static List<String> problems(String extra) {
        return ContractSchema.RUN_REQUEST.validate(JsonMappers.standard().readTree(REQUEST.formatted(extra))).stream()
                .map(ValidationIssue::location).filter(location -> !location.startsWith("/configuration")).toList();
    }

    @Test
    @DisplayName("a run request names the need only when there is one, so older workers read every other request")
    void runRequest() {
        RunRequest without = new RunRequest("1", "20261223-100000-aaaaaa", Instant.parse("2026-12-23T10:00:00Z"),
                Preset.SUSTAINED, null, JsonMappers.standard().readTree("{}"), null);
        assertThat(JsonMappers.standard().writeValueAsString(without)).doesNotContain("evidence");
        assertThat(without.evidenceRequired()).isFalse();

        JsonNode older = JsonMappers.standard().readTree(REQUEST.formatted(""));
        assertThat(problems("")).isEmpty();
        assertThat(JsonMappers.standard().treeToValue(older, RunRequest.class).evidenceRequired()).isFalse();

        JsonNode required = JsonMappers.standard().readTree(REQUEST.formatted(", \"evidence\": {\"required\": true}"));
        assertThat(problems(", \"evidence\": {\"required\": true}")).isEmpty();
        assertThat(JsonMappers.standard().treeToValue(required, RunRequest.class).evidenceRequired()).isTrue();
        assertThat(problems(", \"evidence\": {\"required\": true, \"by\": \"x\"}")).isNotEmpty();
    }

    @Test
    @DisplayName("a monitoring request from before decision 108 is read as needing no evidence, and is written as before")
    void monitoringRequest() {
        MonitoringRequest older = JsonMappers.standard().readValue("""
                { "schemaVersion": "1", "runId": "20261223-100000-aaaaaa", "token": "t", "targetState": "NOT_SET_UP" }
                """, MonitoringRequest.class);
        assertThat(older.evidenceRequired()).isFalse();
        assertThat(JsonMappers.standard().writeValueAsString(older)).doesNotContain("evidenceRequired");

        MonitoringRequest required = new MonitoringRequest("1", "20261223-100000-aaaaaa", "t",
                TargetState.NOT_SET_UP, null, null, true);
        MonitoringRequest read = JsonMappers.standard().readValue(JsonMappers.standard().writeValueAsString(required),
                MonitoringRequest.class);
        assertThat(read.evidenceRequired()).isTrue();
        assertThat(read.withToken("other").withTargetState(TargetState.WITHDRAWN).evidenceRequired())
                .isTrue();
    }
}
