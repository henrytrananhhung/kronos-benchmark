package com.kronos.benchmark.worker.plan;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.model.operation.OperationType;
import com.kronos.benchmark.worker.model.Workload;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OperationPlannerTest {

    private static List<PlannedOperation> plan(String batchId, Workload workload, long seed) {
        return new OperationPlanner(batchId, workload, 1_000, seed).plan();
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
        Workload workload = Workload.sustained("sustained-1", 4_000);
        List<PlannedOperation> plan = plan("run-a-sustained-1", workload, 1);

        assertThat(workload.scheduledOperations()).isEqualTo(270_000);
        assertThat(plan).hasSize(1_999 + 270_000);
        assertThat(plan.subList(0, 1_999)).allMatch(item -> item.type() == OperationType.SPACES);
        assertThat(count(plan.subList(1_999, 271_999), PlannedOperation::type)).isEqualTo(
                Map.of(OperationType.RESERVE, 189_000L, OperationType.SPACES, 54_000L, OperationType.DEPOSIT, 27_000L));
        assertThat(count(plan.subList(1_999, 3_499), PlannedOperation::type)).isEqualTo(
                Map.of(OperationType.RESERVE, 1_050L, OperationType.SPACES, 300L, OperationType.DEPOSIT, 150L));
        assertThat(plan.stream().map(PlannedOperation::uuid).distinct().count()).isEqualTo(plan.size());
        assertThat(plan.stream().filter(item -> item.type() == OperationType.DEPOSIT))
                .allMatch(item -> item.amountMinor() >= 1_000 && item.amountMinor() <= 5_000);
        assertThat(IntStream.range(0, plan.size()).allMatch(i -> plan.get(i).index() == i)).isTrue();
    }

    @Test
    @DisplayName("in a race every user reserves once, and every space is wanted by 12 or 13 users")
    void race() {
        List<PlannedOperation> plan = plan("run-a-race", Workload.race(), 1);
        List<PlannedOperation> race = plan.subList(1_000, 2_000);

        assertThat(plan).hasSize(2_000);
        assertThat(race).allMatch(item -> item.type() == OperationType.RESERVE);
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
}
