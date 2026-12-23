package com.kronos.benchmark.worker.result;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.validator.ContractSchema;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;

/** Results of Phases 3 and 4, which know neither the mix nor the benchmark. They are test data and never migrated. */
class StoredResultsTest {

    private static final Path STORED = Path.of("src", "test", "resources", "stored-results");

    static List<Path> results() throws IOException {
        try (Stream<Path> files = Files.list(STORED)) {
            return files.filter(file -> file.toString().endsWith(".json")).sorted().toList();
        }
    }

    @ParameterizedTest
    @MethodSource("results")
    @DisplayName("a stored result still fits the schema and is read with the same verdict")
    void readable(Path file) throws IOException {
        JsonNode stored = JsonMappers.standard().readTree(Files.readString(file));

        assertThat(stored.has("benchmark")).isFalse();
        assertThat(ContractSchema.RUN_RESULT.validate(stored)).isEmpty();
        RunResult result = JsonMappers.standard().treeToValue(stored, RunResult.class);
        assertThat(result.verdict().name()).isEqualTo(stored.path("verdict").asString());
        assertThat(result.executions()).hasSize(stored.path("executions").size());
    }
}
