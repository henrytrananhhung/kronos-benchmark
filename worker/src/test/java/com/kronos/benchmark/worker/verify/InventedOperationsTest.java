package com.kronos.benchmark.worker.verify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.InvalidOptionsException;
import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.BenchmarkOperations;
import com.kronos.benchmark.core.model.operation.OperationInput;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.run.BenchmarkDefinition;
import com.kronos.benchmark.core.model.run.LoadTiming;
import com.kronos.benchmark.core.model.run.OperationMix;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.run.WorkloadType;
import com.kronos.benchmark.core.validator.ContractSchema;
import com.kronos.benchmark.worker.TestData;
import com.kronos.benchmark.worker.load.GeneratorUsage;
import com.kronos.benchmark.worker.load.K6Summary;
import com.kronos.benchmark.worker.load.LoadResult;
import com.kronos.benchmark.worker.load.OperationRecord;
import com.kronos.benchmark.worker.load.TransportError;
import com.kronos.benchmark.worker.model.Limits;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.model.SeededBatch;
import com.kronos.benchmark.worker.plan.OperationPlanner;
import com.kronos.benchmark.worker.plan.PlanWriter;
import com.kronos.benchmark.worker.plan.PlannedOperation;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CleanupResult;
import com.kronos.benchmark.worker.result.ExecutionResult;
import com.kronos.benchmark.worker.result.Metrics;
import com.kronos.benchmark.worker.result.Preparation;
import com.kronos.benchmark.worker.result.RunResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Plans, writes, measures and reports workloads of two benchmarks that do not exist. They have two and four operations
 * and share no name with the parking benchmark, so this fails when a generic part depends on the three operations of
 * parking. Correctness rules are not tested here, because they belong to one benchmark.
 */
class InventedOperationsTest {

    private static final BenchmarkOperation LOOK = new BenchmarkOperation("look", "looks", Set.of());
    private static final BenchmarkOperation BOOK =
            new BenchmarkOperation("book", "bookings", Set.of(OperationInput.SPACE));
    private static final BenchmarkOperation REFUND =
            new BenchmarkOperation("refund", "refunds", Set.of(OperationInput.AMOUNT));
    private static final BenchmarkOperation EXTEND =
            new BenchmarkOperation("extendStay", "extensions", Set.of(OperationInput.SPACE, OperationInput.AMOUNT));

    private static final BenchmarkOperations TWO = new BenchmarkOperations(List.of(BOOK, LOOK), BOOK, LOOK);
    private static final BenchmarkOperations FOUR =
            new BenchmarkOperations(List.of(LOOK, BOOK, REFUND, EXTEND), BOOK, LOOK);
    private static final long START = 1_797_000_000_000L;

    /** @param mix in another order than the operations, as a request may have it */
    record Example(BenchmarkOperations operations, String mix, Map<String, Integer> planned) {

        Workload workload() {
            return Workload.sustained("sustained-1", 20, 7, 13, 10, 20, JsonMappers.standard()
                    .readValue(mix, OperationMix.class).checked(operations));
        }
    }

    static Stream<Example> examples() {
        return Stream.of(
                new Example(TWO, "{\"look\":40,\"book\":60}", Map.of("book", 55, "look", 36)),
                // 91 operations: 9.1, 40.95, 31.85 and 9.1. The two left over go to the largest fractions.
                new Example(FOUR, "{\"extendStay\":10,\"refund\":35,\"book\":45,\"look\":10}",
                        Map.of("look", 9, "book", 41, "refund", 32, "extendStay", 9)),
                new Example(FOUR, "{\"extendStay\":0,\"refund\":100,\"book\":0,\"look\":0}",
                        Map.of("look", 0, "book", 0, "refund", 91, "extendStay", 0)));
    }

    /** A configuration that offers these operations. The published schema allows only those of parking. */
    private static ParticipantConfiguration configuration(BenchmarkOperations operations) {
        ObjectNode document = (ObjectNode) JsonMappers.standard().readTree(TestData.text("standard-seed"));
        ObjectNode apis = document.putObject("operations");
        for (BenchmarkOperation operation : operations.all()) {
            ObjectNode api = apis.putObject(operation.id()).put("method", "POST").put("path", "/" + operation.id());
            ObjectNode body = api.putObject("body").put("user", "{{user.userId}}");
            if (operation.uses(OperationInput.SPACE)) {
                body.put("space", "{{space.spaceId}}");
            }
            if (operation.uses(OperationInput.AMOUNT)) {
                body.put("cents", "{{deposit.amountMinor}}");
            }
            api.putArray("outcomes").addObject().put("as", "SUCCESS").putArray("status").add(200);
        }
        return JsonMappers.standard().treeToValue(document, ParticipantConfiguration.class);
    }

    private static List<PlannedOperation> plan(Example example, Workload workload) {
        return new OperationPlanner("run-a-" + workload.id(), workload, example.operations(), 1_000, 5).plan();
    }

    private static <K> Map<K, Integer> count(Stream<K> items) {
        return items.collect(Collectors.groupingBy(Function.identity(), Collectors.summingInt(item -> 1)));
    }

    @ParameterizedTest
    @MethodSource("examples")
    @DisplayName("shares, counts and plan follow the operations of the benchmark, in their order")
    void plan(Example example) {
        Workload workload = example.workload();
        List<PlannedOperation> plan = plan(example, workload);
        List<PlannedOperation> measured = plan.subList(workload.warmUpOperations(), plan.size());

        assertThat(workload.mix().shares().keySet()).containsExactlyElementsOf(example.operations().ids());
        assertThat(workload.planned().counts()).isEqualTo(example.planned());
        assertThat(workload.planned().counts().keySet()).containsExactlyElementsOf(example.operations().ids());
        assertThat(measured).hasSize(91);
        for (BenchmarkOperation operation : example.operations().all()) {
            assertThat(measured.stream().filter(item -> item.type().equals(operation))).as(operation.id())
                    .hasSize(example.planned().get(operation.id()))
                    .allMatch(item -> item.space() >= 0 == operation.uses(OperationInput.SPACE))
                    .allMatch(item -> item.amountMinor() > 0 == operation.uses(OperationInput.AMOUNT));
        }
        assertThat(plan.subList(0, workload.warmUpOperations())).allMatch(item -> item.type().equals(LOOK));
        assertThat(plan(example, workload)).as("the same random seed").isEqualTo(plan);
    }

    @ParameterizedTest
    @MethodSource("examples")
    @DisplayName("k6 gets one request for each planned operation and the rules of every operation")
    void files(Example example, @TempDir Path directory) throws IOException {
        Workload workload = example.workload();
        List<PlannedOperation> plan = plan(example, workload);
        new PlanWriter(configuration(example.operations()), example.operations(), List.of("169.254.0.0/16"), directory)
                .write(spec(workload), workload, TestData.batch(20, 80), plan);

        List<JsonNode> lines = Files.readAllLines(directory.resolve("plan.txt")).stream()
                .map(line -> JsonMappers.standard().readTree(line)).toList();
        assertThat(lines).hasSameSizeAs(plan);
        for (int i = 0; i < plan.size(); i++) {
            BenchmarkOperation operation = plan.get(i).type();
            JsonNode body = JsonMappers.standard().readTree(lines.get(i).get(3).asString());
            assertThat(lines.get(i).get(0).asString()).isEqualTo(operation.id());
            assertThat(lines.get(i).get(2).asString()).isEqualTo("/" + operation.id());
            assertThat(body.has("space")).isEqualTo(operation.uses(OperationInput.SPACE));
            assertThat(body.path("cents").asLong()).isEqualTo(plan.get(i).amountMinor());
        }
        JsonNode settings = JsonMappers.standard().readTree(Files.readString(directory.resolve("settings.json")));
        assertThat(settings.path("operations").propertyNames())
                .containsExactlyElementsOf(example.operations().ids());
    }

    private static RunSpec spec(Workload workload) {
        return new RunSpec("1", new BenchmarkDefinition("invented", "1"), "20261217-100000-abcdef", Instant.EPOCH,
                Preset.CUSTOM, 5, 10_000, Limits.PROPOSED, List.of(workload),
                JsonMappers.standard().readTree(TestData.text("standard-seed")));
    }

    /** A load generator at its limit in every respect. */
    private static final GeneratorUsage BUSY = new GeneratorUsage(0, 99.9, 4_000.0, 4, 98.5,
            new GeneratorUsage.Machine(97.5, 100.0, 95.5, 99.5),
            new GeneratorUsage.Network(1_000_000, 2_000_000, 5_000, 900, 70, 4_000), 4_000,
            Map.of(TransportError.DNS, 5L, TransportError.TIMEOUT, 30L));
    private static final LoadTiming TIMING = new LoadTiming(Instant.ofEpochMilli(START - 4_000),
            Instant.ofEpochMilli(START), Instant.ofEpochMilli(START + 13_000), Instant.ofEpochMilli(START + 13_500));

    /** Everything that was planned is answered, one operation after the other. */
    private static Evidence evidence(Example example, Workload workload) {
        List<PlannedOperation> plan = plan(example, workload);
        int warmUp = workload.warmUpOperations();
        List<OperationRecord> records = plan.stream().map(item -> {
            long sent = START + (item.index() - warmUp) * 1_000L / 7;
            return new OperationRecord(item.index(), sent, sent + 5, 200, Outcome.SUCCESS, null, 5, null, 0);
        }).toList();
        LoadResult load = new LoadResult(START, records, 0, new K6Summary(plan.size(), 0, plan.size(), 10),
                new GeneratorUsage(0, null, null, 4, null, null, null, null, null), null);
        SeededBatch batch = TestData.batch(20, 80);
        List<Attempt> attempts = new EvidenceBuilder(configuration(example.operations()), workload, batch)
                .attempts(plan, load, null);
        return new Evidence(workload, Limits.PROPOSED, batch, load, attempts, null, "Not part of this test", null, null);
    }

    @ParameterizedTest
    @MethodSource("examples")
    @DisplayName("metrics and the result file have exactly these operations, and can be read again")
    void result(Example example) {
        Workload workload = example.workload();
        Evidence evidence = evidence(example, workload);
        Metrics metrics = MetricsCalculator.calculate(evidence, example.operations());

        assertThat(metrics.submitted()).isEqualTo(91);
        assertThat(metrics.byOperation().keySet()).containsExactlyElementsOf(
                example.operations().ids().stream().filter(id -> example.planned().get(id) > 0).toList());
        metrics.byOperation().forEach((name, own) ->
                assertThat(own.submitted()).as(name).isEqualTo((long) example.planned().get(name)));
        for (BenchmarkOperation operation : example.operations().all()) {
            assertThat(evidence.excludes(operation)).isEqualTo(example.planned().get(operation.id()) == 0);
        }

        List<Check> checks = PerformanceVerifier.verify(evidence, metrics);
        assertThat(Verifier.verdict(checks)).as(checks.toString()).isEqualTo(Verdict.PASS);
        RunSpec spec = spec(workload);
        ExecutionResult execution = new ExecutionResult(workload, workload.planned(), spec.batchId(workload),
                Verdict.PASS, metrics, null, checks, new Preparation(91, 1_000, 5), BUSY,
                new CleanupResult(true, "Nothing was created"), List.of(), Verdict.PASS, TIMING);
        RunResult result = new RunResult("1", spec.benchmark(), spec.runId(),
                configuration(example.operations()).application(), spec.preset(), Instant.EPOCH, Instant.EPOCH,
                Verdict.PASS, true, List.of("Invented"), false, spec.limits(), List.of(execution), List.of(), null);

        JsonNode written = JsonMappers.standard().valueToTree(result);
        assertThat(ContractSchema.RUN_RESULT.validate(written)).isEmpty();
        assertThat(ContractSchema.RUN_SPEC.validate(JsonMappers.standard().valueToTree(spec))).isEmpty();
        ExecutionResult read =
                JsonMappers.standard().treeToValue(written, RunResult.class).executions().getFirst();
        assertThat(read.workload()).isEqualTo(workload);
        assertThat(read.generator()).isEqualTo(BUSY);
        assertThat(read.timing()).isEqualTo(TIMING);
        assertThat(read.planned().counts()).isEqualTo(example.planned());
        assertThat(read.planned().counts().keySet()).containsExactlyElementsOf(example.operations().ids());
        assertThat(read.metrics().byOperation().keySet()).isEqualTo(metrics.byOperation().keySet());
    }

    @Test
    @DisplayName("the evidence about the load generator changes no check, however busy the computer was")
    void generatorEvidence() {
        Example example = examples().findFirst().orElseThrow();
        Evidence quiet = evidence(example, example.workload());
        LoadResult load = quiet.load();
        Evidence busy = new Evidence(quiet.workload(), quiet.limits(), quiet.batch(),
                new LoadResult(load.measuredStartMillis(), load.records(), load.unreadableLines(), load.summary(), BUSY,
                        TIMING),
                quiet.attempts(), null, "Not part of this test", null, null);
        Metrics metrics = MetricsCalculator.calculate(quiet, example.operations());

        assertThat(MetricsCalculator.calculate(busy, example.operations())).isEqualTo(metrics);
        assertThat(PerformanceVerifier.verify(busy, metrics)).isEqualTo(PerformanceVerifier.verify(quiet, metrics));
    }

    @Test
    @DisplayName("a race sends the race operation of the benchmark, after its own warm-up")
    void race() {
        for (BenchmarkOperations operations : List.of(TWO, FOUR)) {
            Map<String, Integer> shares = operations == TWO ? Map.of("book", 100) : Map.of("book", 100, "look", 0);
            Workload workload = new Workload("race", WorkloadType.RACE, 100, 80, null, null, 20, null, 100, 100,
                    new OperationMix(shares));
            List<PlannedOperation> plan =
                    new OperationPlanner("run-a-race", workload, operations, 1_000, 5).plan();

            assertThat(workload.planned().of(BOOK)).isEqualTo(100);
            assertThat(count(plan.stream().map(item -> item.type().id()))).isEqualTo(Map.of("look", 100, "book", 100));
            assertThat(plan.subList(100, 200)).allMatch(item -> item.type().equals(BOOK) && item.space() >= 0);
        }
    }

    @Test
    @DisplayName("names of another benchmark are refused, also those of parking")
    void otherNames() {
        OperationMix parking = new OperationMix(Map.of("reserve", 70, "spaces", 20, "deposit", 10));
        OperationMix incomplete = new OperationMix(Map.of("look", 50, "book", 50));

        assertThatThrownBy(() -> parking.checked(FOUR)).isInstanceOf(InvalidOptionsException.class)
                .hasMessageContaining("Its operations are look, book, refund, extendStay");
        assertThatThrownBy(() -> incomplete.checked(FOUR)).isInstanceOf(InvalidOptionsException.class)
                .hasMessageContaining("refund is missing");
        assertThatThrownBy(() -> OperationMix.of(FOUR, 40, 30, 20, 20).checked(FOUR))
                .isInstanceOf(InvalidOptionsException.class)
                .hasMessage("The shares of looks, bookings, refunds and extensions must add up to 100%, not 110%");
    }
}
