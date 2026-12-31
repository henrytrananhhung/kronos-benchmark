package com.kronos.benchmark.worker.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.configuration.ManagementPaths;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.run.BenchmarkDefinition;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunStage;
import com.kronos.benchmark.core.model.run.RunState;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.run.WorkloadType;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.core.validator.ContractSchema;
import com.kronos.benchmark.worker.FakeParticipant;
import com.kronos.benchmark.worker.TestData;
import com.kronos.benchmark.worker.config.KeySource;
import com.kronos.benchmark.worker.config.WorkerEnvironment;
import com.kronos.benchmark.worker.exception.ParticipantException;
import com.kronos.benchmark.worker.load.GeneratorUsage;
import com.kronos.benchmark.worker.lock.WorkerLock;
import com.kronos.benchmark.worker.model.Limits;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CheckGroup;
import com.kronos.benchmark.worker.result.CheckRule;
import com.kronos.benchmark.worker.result.CheckStatus;
import com.kronos.benchmark.worker.result.CleanupResult;
import com.kronos.benchmark.worker.result.Conformance;
import com.kronos.benchmark.worker.result.EvidenceSource;
import com.kronos.benchmark.worker.result.ExecutionResult;
import com.kronos.benchmark.worker.result.Latency;
import com.kronos.benchmark.worker.result.Matching;
import com.kronos.benchmark.worker.result.MatchingSummary;
import com.kronos.benchmark.worker.result.Metrics;
import com.kronos.benchmark.worker.result.Preparation;
import com.kronos.benchmark.worker.result.RunResult;
import com.kronos.benchmark.worker.state.ActiveRun;
import com.kronos.benchmark.worker.state.OpenBatch;
import com.kronos.benchmark.worker.state.RunDirectory;
import com.kronos.benchmark.worker.state.StateStore;
import com.kronos.benchmark.worker.verify.VerificationFindings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** A worker may die at any moment. Afterwards every run gets a result, and nothing that was finished is lost. */
class RecoveryTest {

    private static final String RUN = "20261216-100000-abcdef";
    private static final CleanupResult CLEAN = new CleanupResult(true, "clean");
    private static final Workload RACE = Workload.race(1_000);
    private static final Workload FIRST = Workload.sustained("sustained-1", 5_000, 1_500, 180, 4_000, 4_000, ParkingBenchmark.STANDARD_MIX);
    private static final Workload SECOND = Workload.sustained("sustained-2", 5_000, 1_500, 180, 4_000, 4_000, ParkingBenchmark.STANDARD_MIX);

    @TempDir
    private Path directory;

    private final FakeParticipant application = new FakeParticipant();
    private WorkerEnvironment environment;
    private WorkerLock lock;
    private StateStore state;
    private RunDirectory files;
    private RunSpec spec;

    /** A dead worker with a full benchmark of three executions. */
    @BeforeEach
    void start() {
        environment = new WorkerEnvironment(new DataLayout(directory), directory, directory, directory, TestData.LOCAL_TARGETS);
        lock = WorkerLock.acquire(environment.stateDirectory());
        JsonNode configuration = JsonMappers.standard()
                .valueToTree(TestData.configuration("standard-seed", application.baseUrl()));
        spec = new RunSpec("1", ParkingBenchmark.DEFINITION, RUN, Instant.EPOCH, Preset.FULL, 1, 10_000,
                Limits.PROPOSED, List.of(RACE, FIRST, SECOND), configuration);
        files = new RunDirectory(environment.runsDirectory(), RUN);
        files.writeSpec(spec);
        files.writeStatus(status(RunState.RUNNING));
        StateStore dead = new StateStore(environment.stateDirectory(), lock, "dead");
        dead.begin(new ActiveRun(RUN, "dead", "reference-mock", Instant.EPOCH, Instant.EPOCH));
        state = new StateStore(environment.stateDirectory(), lock, "new");
    }

    @AfterEach
    void stop() {
        lock.close();
        application.close();
    }

    private static RunStatus status(RunState value) {
        return new RunStatus("1", RUN, value, RunStage.EXECUTE, "race", 1, 3, Instant.EPOCH, null, null);
    }

    private ExecutionResult execution(Workload workload, CheckStatus status) {
        Latency latency = new Latency(1_000, 1.5, 2.0, 3.25, 4.0, 5.0, 2.5);
        Map<Outcome, Long> outcomes = new EnumMap<>(Outcome.class);
        for (Outcome outcome : Outcome.values()) {
            outcomes.put(outcome, outcome == Outcome.SUCCESS ? 80L : outcome == Outcome.REJECTED ? 920L : 0L);
        }
        Metrics.OperationMetrics all =
                new Metrics.OperationMetrics(1_000, outcomes, Map.of("SPACE_TAKEN", 920L), latency, null);
        Metrics metrics = new Metrics(1_000, 1_000, 0, 2_000, 35.0, all, Map.of("reserve", all),
                List.of(new Metrics.Second(0, 1_000, 1_000, 1_000, 0, 0, 2.0, 3.0, null)), null);
        Check check = new CheckRule("reservation.x", CheckGroup.RESERVATION, "A rule", "Something",
                EvidenceSource.BOTH).result(status, "actual", List.of("space 7"), "hint");
        Matching matching = new Matching(80, 0, 0, 0);
        return ExecutionResults.beforeCleanup(workload, spec.batchId(workload),
                new VerificationFindings(metrics, new MatchingSummary(matching, matching), List.of(check), List.of()),
                new Preparation(1_000, 10, 5), new GeneratorUsage(0, 12.5, 100.0, 16, null, null, null, null, null),
                null, List.of("a note"));
    }

    private void open(Workload workload) {
        JsonFiles.write(environment.stateDirectory().resolve("open-batches").resolve(spec.batchId(workload) + ".json"),
                new OpenBatch(spec.batchId(workload), RUN, "reference-mock", workload, Instant.EPOCH,
                        spec.configuration()));
    }

    private void applicationCleans(Workload workload) {
        application.answer(200, "{\"batchId\":\"" + spec.batchId(workload) + "\",\"status\":\"CLEAN\",\"remaining\":"
                + "{\"users\":0,\"reservations\":0,\"pendingOperations\":0}}");
        application.answer(200, """
                {"batchId":"%s","section":"status","settled":true,"outstanding":0,
                 "snapshotAt":"2026-12-16T10:00:00Z","serverTime":"2026-12-16T10:00:00Z","targetDate":null,
                 "priceMinor":null,"currency":null,
                 "totals":{"reservations":0,"charges":0,"accounts":0,"operations":0},
                 "otherReservationsOnTargetDate":0,"evidence":{"charges":"TRANSACTIONS","balances":"AVAILABLE"}}"""
                .formatted(spec.batchId(workload)));
    }

    private RunResult recover() {
        Recovery recovery = new Recovery(environment, state);
        state.openBatches().forEach(batch -> recovery.recover(batch, TestData.key()));
        assertThat(recovery.finishDeadRuns()).containsExactly(RUN);
        assertThat(files.isFinished()).isTrue();
        assertThat(recovery.finishDeadRuns()).isEmpty();
        return files.readResult();
    }

    @Test
    @DisplayName("a saved execution is read back without any change")
    void roundTrip() {
        ExecutionResult written = ExecutionResults.withCleanup(execution(RACE, CheckStatus.FAIL), CLEAN);
        files.writeExecution(written);

        assertThat(files.readExecution("race")).contains(written);
        assertThat(files.readExecution("sustained-1")).isEmpty();
    }

    @Test
    @DisplayName("death in the second execution: the first one keeps its full result")
    void secondExecution() {
        ExecutionResult race = ExecutionResults.withCleanup(execution(RACE, CheckStatus.PASS), CLEAN);
        files.writeExecution(race);
        open(FIRST);
        applicationCleans(FIRST);

        RunResult result = recover();

        assertThat(result.executions()).hasSize(2);
        assertThat(result.executions().getFirst()).isEqualTo(race);
        assertThat(result.executions().get(1).verdict()).isEqualTo(Verdict.INCOMPLETE);
        assertThat(result.executions().get(1).cleanup().confirmed()).isTrue();
        assertThat(result.verdict()).isEqualTo(Verdict.INCOMPLETE);
        assertThat(result.problems()).anyMatch(problem -> problem.contains("2 of 3"));
        assertThat(state.openBatches()).isEmpty();
    }

    @Test
    @DisplayName("a violation proven before the worker died stays a FAIL")
    void provenViolation() {
        files.writeExecution(ExecutionResults.withCleanup(execution(RACE, CheckStatus.FAIL), CLEAN));
        open(FIRST);
        applicationCleans(FIRST);

        assertThat(recover().verdict()).isEqualTo(Verdict.FAIL);
    }

    @Test
    @DisplayName("death during the cleanup: the verification is kept and the cleanup is completed")
    void duringCleanup() {
        files.writeExecution(execution(RACE, CheckStatus.PASS));
        open(RACE);
        applicationCleans(RACE);

        ExecutionResult race = recover().executions().getFirst();

        assertThat(race.metrics().submitted()).isEqualTo(1_000);
        assertThat(race.verdict()).isEqualTo(Verdict.PASS);
        assertThat(race.checks()).extracting(Check::id).containsExactly("reservation.x");
        assertThat(race.cleanup().confirmed()).isTrue();
    }

    @Test
    @DisplayName("death after the last cleanup: the complete result is written later")
    void beforePublishing() {
        for (Workload workload : spec.workloads()) {
            files.writeExecution(ExecutionResults.withCleanup(execution(workload, CheckStatus.PASS), CLEAN));
        }

        RunResult result = recover();

        assertThat(result.executions()).hasSize(3);
        assertThat(result.verdict()).isEqualTo(Verdict.PASS);
        assertThat(result.problems()).singleElement().asString().contains("completed afterwards");
        assertThat(application.received()).isEmpty();
    }

    @Test
    @DisplayName("death between the result and the status: only the status is written")
    void beforeTheStatus() throws Exception {
        files.writeExecution(ExecutionResults.withCleanup(execution(RACE, CheckStatus.PASS), CLEAN));
        recover();
        byte[] written = Files.readAllBytes(files.resultFile());
        files.writeStatus(status(RunState.RUNNING));

        recover();

        assertThat(Files.readAllBytes(files.resultFile())).isEqualTo(written);
    }

    @ParameterizedTest
    @CsvSource({"PASS, INCOMPLETE", "FAIL, FAIL"})
    @DisplayName("numbers that break the schema are left out, and the run still ends with everything else")
    void impossibleNumbers(CheckStatus status, Verdict expected) {
        ExecutionResult race = ExecutionResults.withCleanup(execution(RACE, status), CLEAN);
        Metrics metrics = race.metrics();
        Metrics negative = new Metrics(metrics.scheduled(), metrics.submitted(), metrics.dropped(), metrics.httpRequests(),
                metrics.launchSpreadMillis(), metrics.total(), metrics.byOperation(),
                List.of(new Metrics.Second(0, 1_000, 1_000, 1_001, -1, 0, 2.0, 3.0, null)), null);
        files.writeExecution(new ExecutionResult(race.workload(), race.planned(), race.batchId(), race.verdict(),
                negative, race.matching(), race.checks(), race.preparation(), race.generator(), race.cleanup(),
                race.notes(), race.correctness(), race.timing()));
        ExecutionResult healthy = ExecutionResults.withCleanup(execution(FIRST, CheckStatus.PASS), CLEAN);
        files.writeExecution(healthy);

        RunResult result = recover();

        assertThat(result.verdict()).isEqualTo(expected);
        assertThat(result.executions().getFirst().verdict()).isEqualTo(expected);
        assertThat(result.executions().getFirst().metrics()).isNull();
        assertThat(result.executions().getFirst().checks()).isEqualTo(race.checks());
        assertThat(result.executions().get(1)).isEqualTo(healthy);
        assertThat(result.problems()).anyMatch(problem -> problem.startsWith("race: ") && problem.contains("numbers"));
    }

    @Test
    @DisplayName("death during the login check: its batch is cleaned, and the finished executions are the result")
    void duringTheLoginCheck() {
        for (Workload workload : spec.workloads()) {
            files.writeExecution(ExecutionResults.withCleanup(execution(workload, CheckStatus.PASS), CLEAN));
        }
        Workload login = new Workload(AuthenticationRunner.ID, WorkloadType.RACE, 9, 80, null, null, 0, null, 9, 9, null);
        open(login);
        applicationCleans(login);

        RunResult result = recover();

        assertThat(result.executions()).hasSize(3);
        assertThat(result.verdict()).isEqualTo(Verdict.PASS);
        assertThat(result.conformance()).isNull();
        assertThat(files.readExecution(AuthenticationRunner.ID)).isEmpty();
        assertThat(state.openBatches()).isEmpty();
    }

    @Test
    @DisplayName("the login check never changes the verdict, but data that it left over is a problem")
    void conformance() {
        ExecutionResult race = ExecutionResults.withCleanup(execution(RACE, CheckStatus.PASS), CLEAN);
        RunSpec one = new RunSpec("1", spec.benchmark(), RUN, Instant.EPOCH, Preset.RACE, 1, 10_000, Limits.PROPOSED,
                List.of(RACE), spec.configuration());
        Check failed = new CheckRule("authentication.reserve", CheckGroup.AUTHENTICATION, "A rule", "401",
                EvidenceSource.OBSERVED).result(CheckStatus.FAIL, "200", List.of("x"), "hint");

        RunResult result = RunResults.publish(files, RunResults.combine(one,
                TestData.configuration("standard-seed").application(), List.of(race), false, List.of(),
                Conformance.of(List.of(failed), new CleanupResult(false, "No answer"))));

        assertThat(result.verdict()).isEqualTo(Verdict.PASS);
        assertThat(files.readResult().conformance().status()).isEqualTo(CheckStatus.FAIL);
        assertThat(result.problems()).singleElement().asString().contains("login check is not removed", "No answer");
    }

    @Test
    @DisplayName("death before the first execution: the run still gets a result")
    void beforeTheFirstExecution() {
        RunResult result = recover();

        assertThat(result.executions()).isEmpty();
        assertThat(result.verdict()).isEqualTo(Verdict.INCOMPLETE);
    }

    @Test
    @DisplayName("the result names the benchmark that the run was planned with")
    void benchmarkOfTheRun() {
        spec = new RunSpec("1", new BenchmarkDefinition("parking-reservation", "7"), RUN, Instant.EPOCH, Preset.FULL, 1,
                10_000, Limits.PROPOSED, spec.workloads(), spec.configuration());
        files.writeSpec(spec);

        assertThat(recover().benchmark()).isEqualTo(new BenchmarkDefinition("parking-reservation", "7"));
    }

    @Test
    @DisplayName("a run from before the benchmark was recorded belongs to version 1, and its files stay as they are")
    void runWithoutBenchmark() throws Exception {
        Path file = environment.runsDirectory().resolve(RUN).resolve("run-spec.json");
        ObjectNode old = (ObjectNode) JsonMappers.standard().readTree(Files.readString(file));
        assertThat(old.remove("benchmark")).isNotNull();
        Files.writeString(file, JsonMappers.standard().writeValueAsString(old));
        byte[] before = Files.readAllBytes(file);
        open(RACE);
        applicationCleans(RACE);

        RunResult result = recover();

        assertThat(result.benchmark()).isEqualTo(new BenchmarkDefinition("parking-reservation", "1"));
        assertThat(result.executions()).singleElement()
                .satisfies(race -> assertThat(race.cleanup().confirmed()).isTrue());
        assertThat(Files.readAllBytes(file)).isEqualTo(before);
    }

    @Test
    @DisplayName("as long as a batch is open, the run waits and keeps its marker")
    void cleanupFails() {
        open(RACE);
        application.answer(403, "");
        Recovery recovery = new Recovery(environment, state);

        assertThatThrownBy(() -> recovery.recover(state.openBatches().getFirst(), TestData.key()))
                .isInstanceOf(ParticipantException.class).hasMessageContaining("stays blocked");
        assertThat(recovery.finishDeadRuns()).isEmpty();
        assertThat(state.openBatches()).hasSize(1);
        assertThat(files.hasResult()).isFalse();
    }

    private OpenBatch openWith(ManagementPaths paths) {
        ObjectNode configuration = (ObjectNode) spec.configuration().deepCopy();
        configuration.set("managementPaths", JsonMappers.standard().valueToTree(paths));
        String batchId = spec.batchId(RACE);
        JsonFiles.write(environment.stateDirectory().resolve("open-batches").resolve(batchId + ".json"),
                new OpenBatch(batchId, RUN, "reference-mock", RACE, Instant.EPOCH, configuration));
        return state.openBatches().getFirst();
    }

    private static ParticipantConfiguration current(String baseUrl) {
        return TestData.configuration("standard-seed", baseUrl);
    }

    private List<String> receivedPaths() {
        return application.received().stream().map(FakeParticipant.Received::path).toList();
    }

    @Test
    @DisplayName("recovery uses the management paths with which the batch was created, also after a change")
    void pathsOfTheBatch() {
        OpenBatch batch = openWith(new ManagementPaths("/old/seed", "/old/audit", "/old/cleanup"));
        applicationCleans(RACE);

        new Recovery(environment, state).recover(batch, TestData.key(), current(application.baseUrl()));

        assertThat(receivedPaths()).containsExactly("/old/cleanup", "/old/audit");
        assertThat(state.openBatches()).isEmpty();
    }

    @Test
    @DisplayName("a marker from before paths were configurable means the standard paths")
    void oldMarker() {
        ((ObjectNode) spec.configuration()).remove("managementPaths");
        open(RACE);
        applicationCleans(RACE);

        new Recovery(environment, state).recover(state.openBatches().getFirst(), TestData.key());

        assertThat(receivedPaths()).containsExactly("/api/cleanup", "/api/audit");
    }

    @Test
    @DisplayName("a wrong cleanup path can be corrected in the configuration")
    void correctedPath() {
        OpenBatch batch = openWith(new ManagementPaths(null, null, "/wrong"));
        application.answer(404, "");
        applicationCleans(RACE);

        new Recovery(environment, state).recover(batch, TestData.key(), current(application.baseUrl()));

        assertThat(receivedPaths()).containsExactly("/wrong", "/api/cleanup", "/api/audit");
        assertThat(state.openBatches()).isEmpty();
    }

    private static ParticipantConfiguration withManagement(ParticipantConfiguration configuration, String auth) {
        ObjectNode document = JsonMappers.standard().valueToTree(configuration);
        document.set("managementAuth", JsonMappers.standard().readTree(auth));
        return JsonMappers.standard().treeToValue(document, ParticipantConfiguration.class);
    }

    @Test
    @DisplayName("without the key of the earlier run, a batch is cleaned once the configuration says that none is needed")
    void keyNoLongerNeeded() {
        open(RACE);
        OpenBatch batch = state.openBatches().getFirst();
        KeySource nothing = application -> {
            throw new KronosException("There is no management key");
        };
        Recovery recovery = new Recovery(environment, state);

        assertThatThrownBy(() -> recovery.recover(batch, nothing, current(application.baseUrl())))
                .isInstanceOf(ParticipantException.class).hasMessageContaining("There is no management key");
        assertThat(state.openBatches()).as("a key that is needed stays needed").hasSize(1);

        applicationCleans(RACE);
        recovery.recover(batch, nothing, withManagement(current(application.baseUrl()), "{\"type\":\"NONE\"}"));
        assertThat(application.received()).hasSize(2).allMatch(request -> request.authorization() == null);
        assertThat(state.openBatches()).isEmpty();
    }

    @Test
    @DisplayName("a batch that was created with a key is cleaned with the key, also when none is needed today")
    void keyOfTheBatch() {
        open(RACE);
        applicationCleans(RACE);

        new Recovery(environment, state).recover(state.openBatches().getFirst(), TestData.key(),
                withManagement(current(application.baseUrl()), "{\"type\":\"NONE\"}"));

        assertThat(application.received()).hasSize(2)
                .allMatch(request -> request.authorization().equals("Bearer " + TestData.KEY));
    }

    @Test
    @DisplayName("a batch is never cleaned at another address")
    void otherAddress() {
        OpenBatch batch = openWith(new ManagementPaths(null, null, "/wrong"));
        application.answer(404, "");
        try (FakeParticipant other = new FakeParticipant()) {
            assertThatThrownBy(() -> new Recovery(environment, state).recover(
                    batch, TestData.key(), current(other.baseUrl()))).isInstanceOf(ParticipantException.class);
            assertThat(other.received()).isEmpty();
        }
        assertThat(state.openBatches()).hasSize(1);
    }

    private void keep(Workload workload) {
        JsonFiles.write(environment.stateDirectory().resolve("open-batches").resolve(spec.batchId(workload) + ".json"),
                new OpenBatch(spec.batchId(workload), RUN, "reference-mock", workload, Instant.EPOCH,
                        spec.configuration(), true, null, null));
    }

    private RunResult publishedWithKeptRace() {
        RunSpec one = new RunSpec("1", spec.benchmark(), RUN, Instant.EPOCH, Preset.RACE, 1, 10_000, Limits.PROPOSED,
                List.of(RACE), spec.configuration());
        files.writeSpec(one);
        ExecutionResult race = ExecutionResults.withCleanup(execution(RACE, CheckStatus.PASS), CleanupResult.kept());
        files.writeExecution(race);
        keep(RACE);
        return RunResults.publish(files, RunResults.combine(one, TestData.configuration("standard-seed").application(),
                List.of(race), false, List.of(), null));
    }

    @Test
    @DisplayName("the verdict judges the benchmark alone: kept or failed cleanup does not change a pass")
    void verdictWithoutCleanup() {
        ExecutionResult passed = execution(RACE, CheckStatus.PASS);

        assertThat(ExecutionResults.withCleanup(passed, CleanupResult.kept()).verdict()).isEqualTo(Verdict.PASS);
        assertThat(ExecutionResults.withCleanup(passed, new CleanupResult(false, "No answer")).verdict())
                .isEqualTo(Verdict.PASS);
        assertThat(ExecutionResults.withCleanup(execution(RACE, CheckStatus.FAIL), CLEAN).verdict())
                .isEqualTo(Verdict.FAIL);
        assertThat(ExecutionResults.withCleanup(passed, CLEAN).checks()).extracting(Check::id)
                .doesNotContain("cleanup.confirmed");
    }

    @Test
    @DisplayName("kept test data is a state of the cleanup, not a problem of the run")
    void keptIsNoProblem() {
        RunResult result = publishedWithKeptRace();

        assertThat(result.verdict()).isEqualTo(Verdict.PASS);
        assertThat(result.problems()).isEmpty();
        assertThat(result.executions().getFirst().cleanup().retained()).isTrue();
        assertThat(ContractSchema.RUN_RESULT.validate(JsonFiles.read(files.resultFile(), JsonNode.class))).isEmpty();
        assertThat(JsonFiles.read(files.resultFile(), JsonNode.class).at("/executions/0/cleanup/retained").asBoolean())
                .isTrue();
    }

    @Test
    @DisplayName("a confirmed cleanup of kept data is written into the result, and the verdict stays")
    void keptThenCleaned() {
        publishedWithKeptRace();
        applicationCleans(RACE);

        new Recovery(environment, state).recover(state.openBatches().getFirst(), TestData.key());

        RunResult result = files.readResult();
        assertThat(result.verdict()).isEqualTo(Verdict.PASS);
        assertThat(result.executions().getFirst().cleanup().confirmed()).isTrue();
        assertThat(result.executions().getFirst().cleanup().retained()).isFalse();
        assertThat(files.readExecution("race")).hasValueSatisfying(race -> assertThat(race.cleanup().confirmed()).isTrue());
        assertThat(state.openBatches()).isEmpty();
    }

    @Test
    @DisplayName("a failed cleanup of kept data keeps the marker, the data and the reason, and changes no result")
    void keptCleanupFails() throws Exception {
        publishedWithKeptRace();
        byte[] before = Files.readAllBytes(files.resultFile());
        application.answer(403, "");

        assertThatThrownBy(() -> new Recovery(environment, state).recover(state.openBatches().getFirst(), TestData.key()))
                .isInstanceOf(ParticipantException.class);

        assertThat(state.openBatches()).singleElement().satisfies(batch -> {
            assertThat(batch.retained()).isTrue();
            assertThat(batch.problem()).isNotBlank();
            assertThat(batch.problemAt()).isNotNull();
        });
        assertThat(Files.readAllBytes(files.resultFile())).isEqualTo(before);
    }

    @Test
    @DisplayName("a dead run whose only open batch is kept is completed without waiting for that batch")
    void deadRunWithKeptData() {
        files.writeExecution(ExecutionResults.withCleanup(execution(RACE, CheckStatus.PASS), CLEAN));
        files.writeExecution(ExecutionResults.withCleanup(execution(FIRST, CheckStatus.PASS), CLEAN));
        files.writeExecution(ExecutionResults.withCleanup(execution(SECOND, CheckStatus.PASS), CleanupResult.kept()));
        keep(SECOND);

        assertThat(new Recovery(environment, state).finishDeadRuns()).containsExactly(RUN);
        state.forgetDeadRun();

        assertThat(files.readResult().verdict()).isEqualTo(Verdict.PASS);
        assertThat(state.openBatches()).singleElement().satisfies(batch -> assertThat(batch.retained()).isTrue());
        assertThat(environment.stateDirectory().resolve("active-run.json")).doesNotExist();
    }

    @Test
    @DisplayName("a damaged run folder does not block the others")
    void damagedFolder() throws Exception {
        Path damaged = Files.createDirectories(environment.runsDirectory().resolve("20250101-000000-damage"));
        Files.writeString(damaged.resolve("run-spec.json"), "{");

        recover();
    }
}
