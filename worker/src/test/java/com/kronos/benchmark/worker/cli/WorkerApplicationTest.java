package com.kronos.benchmark.worker.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.worker.FakeParticipant;
import com.kronos.benchmark.worker.TestData;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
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
        return execute(Map.of("KRONOS_MANAGEMENT_KEY", TestData.KEY), arguments);
    }

    private int execute(Map<String, String> variables, String... arguments) {
        Map<String, String> all = new HashMap<>(variables);
        all.put("KRONOS_DATA_DIR", directory.resolve("data").toString());
        CommandLine command = WorkerApplication.commandLine(all);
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
    @DisplayName("the command line works without a key only when the configuration says that none is needed")
    void managementAuthentication() throws IOException {
        try (FakeParticipant application = new FakeParticipant()) {
            application.answer(200, """
                            {"batchId":"batch-1","status":"CLEAN",
                             "remaining":{"users":0,"reservations":0,"pendingOperations":0}}""")
                    .answer(200, """
                            {"batchId":"batch-1","section":"status","settled":true,"outstanding":0,
                             "snapshotAt":"2026-12-16T10:00:00Z","serverTime":"2026-12-16T10:00:00Z",
                             "targetDate":null,"priceMinor":null,"currency":null,
                             "totals":{"reservations":0,"charges":0,"accounts":0,"operations":0},
                             "otherReservationsOnTargetDate":0,
                             "evidence":{"charges":"TRANSACTIONS","balances":"AVAILABLE"}}""");
            Map<String, String> noKey = Map.of("KRONOS_ALLOW_PRIVATE_TARGETS", "true");
            Path open = write("no-authentication", application.baseUrl());
            Path protectedByKey = write("no-login", application.baseUrl());

            assertThat(execute(noKey, "cleanup", "--config", protectedByKey.toString(), "--batch", "batch-1"))
                    .isEqualTo(ExitCode.REFUSED);
            assertThat(output.toString()).contains("no usable management key");
            assertThat(application.received()).isEmpty();

            // Outside the worker image, the lock of k6 is missing, so only there the cleanup is really sent.
            output.getBuffer().setLength(0);
            execute(noKey, "cleanup", "--config", open.toString(), "--batch", "batch-1");
            assertThat(output.toString()).doesNotContain("management key").containsAnyOf("batch-1 is clean", "setpriv");
            assertThat(application.received()).allMatch(request -> request.authorization() == null);
        }
    }

    private Path write(String example, String baseUrl) throws IOException {
        return Files.writeString(directory.resolve(example + ".json"),
                TestData.text(example).replaceFirst("http://mock[a-z-]*:8080", baseUrl));
    }

    @Test
    @DisplayName("a broken configuration is explained with the place of the problem")
    void brokenConfiguration() throws IOException {
        Path file = Files.writeString(directory.resolve("broken.json"), "{\"specVersion\":\"1\"}");

        assertThat(execute("validate", "--config", file.toString())).isEqualTo(ExitCode.USAGE);
        assertThat(output.toString()).contains("The configuration cannot be used", "application");
    }
}
