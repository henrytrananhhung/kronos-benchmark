package com.kronos.benchmark.worker.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.worker.TestData;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import picocli.CommandLine;

class WorkerApplicationTest {

    @TempDir
    private Path directory;
    private final StringWriter output = new StringWriter();

    private int execute(String... arguments) {
        CommandLine command = WorkerApplication.commandLine(Map.of(
                "KRONOS_MANAGEMENT_KEY", TestData.KEY,
                "KRONOS_DATA_DIR", directory.resolve("data").toString()));
        command.setOut(new PrintWriter(output, true));
        command.setErr(new PrintWriter(output, true));
        return command.execute(arguments);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "run --config x --preset race --users 10",
        "run --config x --preset sustained --rate 10",
        "run --config x --preset full --duration 5",
        "run --config x --preset race --max-vus 10",
        "run --config x --rate 0",
        "run --config x --max-vus 5 --pre-allocated-vus 6",
        "run --config x --force",
        "recover --force",
        "run",
        "cleanup --config x --batch ../../etc"})
    @DisplayName("official presets are fixed, and there is no way to force anything")
    void wrongUsage(String arguments) {
        assertThat(execute(arguments.split(" "))).as(output.toString()).isEqualTo(ExitCode.USAGE);
        assertThat(directory.resolve("data")).doesNotExist();
    }

    @Test
    @DisplayName("a broken configuration is explained with the place of the problem")
    void brokenConfiguration() throws IOException {
        Path file = Files.writeString(directory.resolve("broken.json"), "{\"specVersion\":\"1\"}");

        assertThat(execute("validate", "--config", file.toString())).isEqualTo(ExitCode.USAGE);
        assertThat(output.toString()).contains("The configuration cannot be used", "application");
    }
}
