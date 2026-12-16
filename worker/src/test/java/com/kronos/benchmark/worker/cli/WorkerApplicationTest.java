package com.kronos.benchmark.worker.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.worker.TestData;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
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

    @Test
    @DisplayName("the help of run explains the mix with its official minimum, without format warnings")
    void runHelp() {
        PrintStream original = System.err;
        ByteArrayOutputStream warnings = new ByteArrayOutputStream();
        System.setErr(new PrintStream(warnings, true, StandardCharsets.UTF_8));
        try {
            execute("run", "--help");
        } finally {
            System.setErr(original);
        }

        assertThat(output.toString().replaceAll("\\s+", " ")).contains("at least 70% reservations");
        assertThat(output + warnings.toString(StandardCharsets.UTF_8)).doesNotContain("Could not format");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "run --config x --preset race --users 10",
        "run --config x --preset sustained --rate 10",
        "run --config x --preset full --duration 5",
        "run --config x --preset race --max-vus 10",
        "run --config x --rate 0",
        "run --config x --max-vus 5 --pre-allocated-vus 6",
        "run --config x --preset trial --users 5",
        "run --config x --preset sustained --pre-allocated-vus 1499",
        "run --config x --preset sustained --mix 69,21,10",
        "run --config x --preset full --mix 70,20,9",
        "run --config x --preset custom --rate 10",
        "run --config x --preset custom --shape race --rate 10",
        "run --config x --preset custom --shape sustained --mix 70,20",
        "run --config x --preset custom --shape sustained --rate 1500 --duration 181",
        "run --config x --preset custom --shape sustained --executions 6",
        "run --config x --force",
        "recover --force",
        "run",
        "cleanup --config x --batch ../../etc"})
    @DisplayName("official requirements and the fixed trial hold, wrong custom loads are refused, nothing can be forced")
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
