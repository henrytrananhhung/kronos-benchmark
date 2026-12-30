package com.kronos.benchmark.worker.plan;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.run.OperationMix;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunOptions;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.run.WorkloadType;
import com.kronos.benchmark.core.model.run.Workloads;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OperationPlannerTest {

    private static List<PlannedOperation> plan(String batchId, Workload workload, long seed) {
        return new OperationPlanner(batchId, workload, ParkingBenchmark.OPERATIONS, 1_000, seed).plan();
    }

    private static OperationMix mix(int... shares) {
        return OperationMix.of(ParkingBenchmark.OPERATIONS, shares);
    }

    private static <K> Map<K, Long> count(List<PlannedOperation> plan, Function<PlannedOperation, K> key) {
        return plan.stream().collect(Collectors.groupingBy(key, Collectors.counting()));
    }

    /** Everything that the random seed decides. */
    private static List<List<Object>> choices(List<PlannedOperation> plan) {
        return plan.stream().map(item -> List.<Object>of(item.type(), item.user(), item.space(), item.amountMinor()))
                .toList();
    }

    @Test
    @DisplayName("the official sustained plan has 270,000 operations, 70/20/10, and the same mix in every second")
    void sustained() {
        Workload workload = Workload.sustained("sustained-1", 5_000, 1_500, 180, 4_000, 4_000, ParkingBenchmark.STANDARD_MIX);
        List<PlannedOperation> plan = plan("run-a-sustained-1", workload, 1);

        assertThat(workload.scheduledOperations()).isEqualTo(270_000);
        assertThat(plan).hasSize(1_999 + 270_000);
        assertThat(plan.subList(0, 1_999)).allMatch(item -> item.type() == ParkingBenchmark.READ_SPACES);
        assertThat(count(plan.subList(1_999, 271_999), PlannedOperation::type)).isEqualTo(
                Map.of(ParkingBenchmark.RESERVE, 189_000L, ParkingBenchmark.READ_SPACES, 54_000L,
                        ParkingBenchmark.DEPOSIT, 27_000L));
        assertThat(count(plan.subList(1_999, 3_499), PlannedOperation::type)).isEqualTo(
                Map.of(ParkingBenchmark.RESERVE, 1_050L, ParkingBenchmark.READ_SPACES, 300L,
                        ParkingBenchmark.DEPOSIT, 150L));
        assertThat(plan.stream().map(PlannedOperation::uuid).distinct().count()).isEqualTo(plan.size());
        assertThat(plan.stream().filter(item -> item.type() == ParkingBenchmark.DEPOSIT))
                .allMatch(item -> item.amountMinor() >= 1_000 && item.amountMinor() <= 5_000);
        assertThat(IntStream.range(0, plan.size()).allMatch(i -> plan.get(i).index() == i)).isTrue();
    }

    @Test
    @DisplayName("in a race every user reserves once, and every space is wanted by 12 or 13 users")
    void race() {
        List<PlannedOperation> plan = plan("run-a-race", Workload.race(1_000), 1);
        List<PlannedOperation> race = plan.subList(1_000, 2_000);

        assertThat(plan).hasSize(2_000);
        assertThat(race).allMatch(item -> item.type() == ParkingBenchmark.RESERVE);
        assertThat(race).extracting(PlannedOperation::user).doesNotHaveDuplicates().hasSize(1_000);
        assertThat(count(race, PlannedOperation::space)).hasSize(80)
                .allSatisfy((space, users) -> assertThat(users).isBetween(12L, 13L));
    }

    @Test
    @DisplayName("the same random seed repeats the choices, but never an operation ID")
    void randomSeed() {
        Workload trial = Workload.trial(50, 20, 15, 20, 40);
        List<PlannedOperation> first = plan("run-a-trial", trial, 7);
        List<PlannedOperation> again = plan("run-b-trial", trial, 7);

        assertThat(choices(again)).isEqualTo(choices(first));
        assertThat(choices(plan("run-c-trial", trial, 8))).isNotEqualTo(choices(first));
        assertThat(again).extracting(PlannedOperation::uuid)
                .doesNotContainAnyElementsOf(first.stream().map(PlannedOperation::uuid).toList());
    }

    /**
     * Fingerprint of a whole plan: index, type, user, space, amount and ID of every operation. The type is written in
     * capitals, as the enum of the first versions did, so that fingerprints recorded with them stay comparable.
     */
    private static String fingerprint(List<PlannedOperation> plan) throws NoSuchAlgorithmException {
        StringBuilder text = new StringBuilder();
        plan.forEach(item -> text.append(item.index()).append(',')
                .append(item.type().id().toUpperCase(Locale.ROOT)).append(',').append(item.user())
                .append(',').append(item.space()).append(',').append(item.amountMinor()).append(',').append(item.uuid())
                .append('\n'));
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(text.toString().getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("plans with 70/20/10 are exactly those of the planner before Phase 4.2, for the same random seed")
    void samePlansAsBefore() throws NoSuchAlgorithmException {
        // Captured with the planner of commit a8affa6, before the mix became configurable.
        assertThat(fingerprint(plan("run-a-sustained-1", Workloads.of(Preset.SUSTAINED, RunOptions.DEFAULTS)
                .getFirst(), 1))).isEqualTo("5a2ea2f0c15e35e6912f859f8beb392730c9d3d594dd5f27dc59c0a2e5af7d41");
        assertThat(fingerprint(plan("run-a-sustained-2", Workload.sustained("sustained-2", 5_000, 1_500, 180, 4_000,
                4_000, ParkingBenchmark.STANDARD_MIX), 42)))
                .isEqualTo("eddb937fcbfdf5b0d2ff3ce2c9e2d47bdf2af125c6ef82557516b49db2a8418a");
        assertThat(fingerprint(plan("run-a-race", Workloads.of(Preset.RACE, RunOptions.DEFAULTS).getFirst(), 1)))
                .isEqualTo("71b8ffa98b1e3798a05c67693e010c0561d1ff0b56fbd76bfc51c7457eecb3b6");
        assertThat(fingerprint(plan("run-a-trial", Workloads.trial(), 7)))
                .isEqualTo("bde77f7fb642cb752a4ac86d3d7732bca19fcf8f0cdcccc0f19c90b7ea4e009f");
    }

    @Test
    @DisplayName("a mix whose names arrive in another order gives exactly the same plan")
    void orderOfNames() throws NoSuchAlgorithmException {
        RunOptions options = JsonMappers.standard().readValue("""
                {"shape":"SUSTAINED","mix":{"deposit":10,"spaces":20,"reserve":70}}""", RunOptions.class);
        Workload other = Workloads.of(Preset.CUSTOM, options).getFirst();
        Workload usual = Workloads.of(Preset.CUSTOM, new RunOptions(null, null, null, null, null, null,
                WorkloadType.SUSTAINED, null, null)).getFirst();

        assertThat(fingerprint(plan("run-a-sustained-1", other, 7)))
                .isEqualTo(fingerprint(plan("run-a-sustained-1", usual, 7)))
                // Captured at commit e410f53, when a mix still had three fixed fields.
                .isEqualTo("17f78eaf57d392c89dc6c0075cf80740e7260382b622375ffbb934965971cba5");
    }

    @Test
    @DisplayName("other mixes, with incomplete groups and excluded operations, keep their plans too")
    void samePlansOfOtherMixes() throws NoSuchAlgorithmException {
        // Captured at commit e410f53, when a mix still had three fixed fields.
        assertThat(fingerprint(plan("run-a-sustained-1", Workload.sustained("sustained-1", 30, 7, 13, 10, 20,
                mix(33, 33, 34)), 3))).isEqualTo("efac85f98267a4811a58e2337b5665c7fdf9ffc62a842d1460ad5ef295d6a921");
        assertThat(fingerprint(plan("run-a-sustained-1", Workload.sustained("sustained-1", 100, 100, 10, 100, 200,
                mix(75, 0, 25)), 5))).isEqualTo("e80cee493a7937a5212e24cfc465f58a02fda7197743e0d4a048c42b86c4768b");
        assertThat(fingerprint(plan("run-a-sustained-1", Workload.sustained("sustained-1", 30, 7, 13, 10, 20,
                mix(0, 100, 0)), 3))).isEqualTo("c499f244abc1007ccbd8b336ffa6e7da4bc55a45439340a63dfc894ae05524b4");
    }

    @Test
    @DisplayName("the plan has exactly the counts of the mix, also when they do not divide evenly")
    void mixes() {
        for (OperationMix mix : List.of(ParkingBenchmark.RACE_MIX, mix(0, 100, 0),
                mix(0, 0, 100), mix(50, 30, 20), mix(33, 33, 34),
                mix(80, 10, 10))) {
            Workload workload = Workload.sustained("sustained-1", 30, 7, 13, 10, 20, mix);
            List<PlannedOperation> plan = plan("run-a-sustained-1", workload, 3);
            List<PlannedOperation> measured = plan.subList(workload.warmUpOperations(), plan.size());

            assertThat(measured).as(mix.toString()).hasSize(91);
            for (BenchmarkOperation type : ParkingBenchmark.OPERATIONS.all()) {
                assertThat(measured.stream().filter(item -> item.type().equals(type)).count()).as("%s %s", mix, type)
                        .isEqualTo(workload.planned().of(type));
            }
            assertThat(plan.subList(0, workload.warmUpOperations()))
                    .allMatch(item -> item.type() == ParkingBenchmark.READ_SPACES);
            assertThat(choices(plan("run-b-sustained-1", workload, 3))).isEqualTo(choices(plan));
        }
    }

    @Test
    @DisplayName("an excluded operation never appears in the measured part, and every complete group has the mix")
    void excluded() {
        Workload workload = Workload.sustained("sustained-1", 100, 100, 10, 100, 200, mix(75, 0, 25));
        List<PlannedOperation> measured = plan("run-a-sustained-1", workload, 5)
                .subList(workload.warmUpOperations(), workload.warmUpOperations() + 1_000);

        assertThat(measured).noneMatch(item -> item.type() == ParkingBenchmark.READ_SPACES);
        for (int start = 0; start < 1_000; start += 4) {
            assertThat(count(measured.subList(start, start + 4), PlannedOperation::type))
                    .isEqualTo(Map.of(ParkingBenchmark.RESERVE, 3L, ParkingBenchmark.DEPOSIT, 1L));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 80, 100, 200, 500})
    @DisplayName("a smaller race gives every user one reservation and spreads the users over the 80 spaces")
    void smallerRace(int users) {
        List<PlannedOperation> race = plan("run-a-race", Workload.race(users), 1).subList(users, 2 * users);

        assertThat(race).allMatch(item -> item.type() == ParkingBenchmark.RESERVE);
        assertThat(race).extracting(PlannedOperation::user).doesNotHaveDuplicates().hasSize(users);
        assertThat(count(race, PlannedOperation::space)).hasSize(Math.min(users, 80));
    }
}
