package com.kronos.benchmark.worker.verify;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import com.kronos.benchmark.worker.result.Check;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Compares everything that the verification reports with files recorded at commit 1694e8b: check IDs, order, texts,
 * statuses, offenders, metrics, matching, notes and verdict. The other tests say what a rule means; this one notices
 * every side effect of a change. After an intended change, look at the difference and copy the file that the failed
 * test wrote to {@code build/verification} into {@code src/test/resources/verification}.
 */
class VerificationOutputTest {

    private static final Path ACTUAL = Path.of("build", "verification");

    @Test
    @DisplayName("whole runs of every kind are reported exactly as before")
    void wholeRuns() throws IOException {
        Map<String, Scenario> runs = new LinkedHashMap<>();
        runs.put("correct run", new Scenario());
        runs.put("violations in every group", violations());
        runs.put("without any audit", run(scenario -> scenario.auditReadable = false));
        runs.put("k6 crashed and the application is not finished", run(scenario -> {
            scenario.k6Finished = false;
            scenario.settled = false;
        }));
        runs.put("load not delivered", run(scenario -> {
            scenario.attempts.removeLast();
            scenario.attempts.removeLast();
            scenario.account("u3", 0, 0, 0);
            scenario.dropped = 2;
        }));
        runs.put("race with one winner per space", race(80));
        runs.put("race with a missing winner", race(79));
        runs.put("reads only", readsOnly());
        runs.put("deposits only, with a reservation that nobody requested", depositsOnly());

        List<String> lines = new ArrayList<>();
        runs.forEach((name, scenario) -> {
            lines.add("## " + name);
            lines.addAll(report(scenario, 0));
        });
        lines.add("## records with an invalid index");
        lines.addAll(changes(report(new Scenario(), 2)));
        compare("whole-runs.txt", lines);
    }

    @Test
    @DisplayName("every single damage changes exactly the same lines of the report as before")
    void damages() throws IOException {
        List<String> lines = new ArrayList<>();
        VerifierTest.damages().forEach(arguments -> {
            lines.add("## " + arguments.get()[0]);
            lines.addAll(changes(report(run(damageOf(arguments.get()[3])), 0)));
        });
        compare("damages.txt", lines);
    }

    @SuppressWarnings("unchecked")
    private static Consumer<Scenario> damageOf(Object argument) {
        return (Consumer<Scenario>) argument;
    }

    private static Scenario run(Consumer<Scenario> damage) {
        Scenario scenario = new Scenario();
        damage.accept(scenario);
        return scenario;
    }

    private static Scenario violations() {
        return run(scenario -> {
            scenario.reserve(1, "u3", "s1", Outcome.SUCCESS, null, "r3");
            scenario.store("r3", "u3", "s1");
            scenario.reserve(2, "u1", "s3", Outcome.REJECTED, RejectionReason.BOOKING_CLOSED, null);
            scenario.reserve(6, "u2", "s3", Outcome.TECHNICAL_ERROR, null, null);
            scenario.deposit(7, "u1", 1_000, Outcome.UNKNOWN);
            scenario.deposit(8, "u2", 1_000, Outcome.PENDING);
            scenario.auditPrice = 900;
            scenario.otherReservations = 1;
            scenario.extraTotal = 1;
        });
    }

    /** 100 users for 80 spaces. The board shows what is stored. */
    private static Scenario race(int winners) {
        Scenario scenario = WorkloadRulesTest.race(100, winners);
        scenario.boardReserved =
                IntStream.rangeClosed(1, winners).mapToObj(space -> "s" + space).collect(Collectors.toSet());
        return scenario;
    }

    private static Scenario readsOnly() {
        Scenario scenario = WorkloadRulesTest.only(WorkloadRulesTest.mix(0, 100, 0), 2);
        scenario.attempts.add(WorkloadRulesTest.read(0));
        scenario.attempts.add(WorkloadRulesTest.read(1));
        return scenario;
    }

    private static Scenario depositsOnly() {
        Scenario scenario = WorkloadRulesTest.only(WorkloadRulesTest.mix(0, 0, 100), 1);
        scenario.deposit(0, "u3", 2_000, Outcome.SUCCESS);
        scenario.account("u3", 1, 2_000, 0);
        scenario.store("r9", "u1", "s1");
        scenario.account("u1", 0, 0, 1_000);
        scenario.boardReserved = new HashSet<>(List.of("s1"));
        return scenario;
    }

    /** One line per fact, so that a difference names the check it belongs to. */
    private static List<String> report(Scenario scenario, long invalidIndexes) {
        VerificationFindings findings = Verifier.verify(scenario.build(), invalidIndexes);
        List<String> lines = new ArrayList<>();
        lines.add("verdict " + Verifier.verdict(findings.checks()));
        lines.add("order " + findings.checks().stream().map(Check::id).collect(Collectors.joining(" ")));
        findings.checks().forEach(check -> lines.add("check " + JsonMappers.standard().writeValueAsString(check)));
        lines.add("matching " + JsonMappers.standard().writeValueAsString(findings.matching()));
        ObjectNode metrics = JsonMappers.standard().valueToTree(findings.metrics());
        // A line of its own, so that the numbers recorded before Phase 5 can be compared unchanged.
        JsonNode completion = metrics.remove("completion");
        lines.add("metrics " + metrics);
        if (completion != null) {
            lines.add("completion " + completion);
        }
        findings.notes().forEach(note -> lines.add("note " + note));
        return lines;
    }

    /** The lines that a correct run does not have. */
    private static List<String> changes(List<String> report) {
        List<String> changes = new ArrayList<>(report);
        changes.removeAll(report(new Scenario(), 0));
        return changes;
    }

    private static void compare(String file, List<String> actual) throws IOException {
        Files.createDirectories(ACTUAL);
        Files.writeString(ACTUAL.resolve(file), String.join("\n", actual) + "\n");
        try (InputStream recorded = VerificationOutputTest.class.getResourceAsStream("/verification/" + file)) {
            assertThat(recorded).as("recorded file " + file).isNotNull();
            assertThat(actual).isEqualTo(
                    new String(recorded.readAllBytes(), StandardCharsets.UTF_8).lines().toList());
        }
    }
}
