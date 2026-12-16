package com.kronos.benchmark.worker.plan;

import com.kronos.benchmark.core.model.operation.OperationType;
import com.kronos.benchmark.worker.model.Workload;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * Decides what every operation does. The same random seed gives the same choices. Users may repeat spaces and amounts,
 * as real users do.
 */
public final class OperationPlanner {

    /** 70% reservations, 20% reads, 10% deposits. */
    private static final List<OperationType> MIX = List.of(
            OperationType.RESERVE, OperationType.RESERVE, OperationType.RESERVE, OperationType.RESERVE,
            OperationType.RESERVE, OperationType.RESERVE, OperationType.RESERVE,
            OperationType.SPACES, OperationType.SPACES, OperationType.DEPOSIT);
    private static final int LARGEST_DEPOSIT = 5;

    private final String batchId;
    private final Workload workload;
    private final long priceMinor;
    private final Random random;

    public OperationPlanner(String batchId, Workload workload, long priceMinor, long randomSeed) {
        this.batchId = batchId;
        this.workload = workload;
        this.priceMinor = priceMinor;
        // Two executions of the same run get different choices.
        this.random = new Random(randomSeed * 31 + workload.id().hashCode());
    }

    /** The warm-up reads come first, then the measured operations. */
    public List<PlannedOperation> plan() {
        List<PlannedOperation> plan = new ArrayList<>();
        for (int i = 0; i < workload.warmUpOperations(); i++) {
            plan.add(operation(i, OperationType.SPACES, i % workload.users(), -1));
        }
        if (workload.isRace()) {
            planRace(plan);
        } else {
            planSustained(plan);
        }
        return plan;
    }

    private void planRace(List<PlannedOperation> plan) {
        // A shuffled assignment: 12 or 13 users for every space, independent of the order in which k6 starts them.
        List<Integer> spaces = new ArrayList<>(IntStream.range(0, workload.users())
                .mapToObj(i -> i % workload.spaces()).toList());
        Collections.shuffle(spaces, random);
        for (int user = 0; user < workload.users(); user++) {
            plan.add(operation(plan.size(), OperationType.RESERVE, user, spaces.get(user)));
        }
    }

    private void planSustained(List<PlannedOperation> plan) {
        int count = workload.scheduledOperations();
        OperationType[] group = MIX.toArray(OperationType[]::new);
        for (int i = 0; i < count; i++) {
            int position = i % group.length;
            if (position == 0) {
                Collections.shuffle(Arrays.asList(group), random);
            }
            OperationType type = group[position];
            int space = type == OperationType.RESERVE ? random.nextInt(workload.spaces()) : -1;
            plan.add(operation(plan.size(), type, random.nextInt(workload.users()), space));
        }
    }

    private PlannedOperation operation(int index, OperationType type, int user, int space) {
        long amount = type == OperationType.DEPOSIT ? priceMinor * (1 + random.nextInt(LARGEST_DEPOSIT)) : 0;
        // Derived from batch and index, so an ID can never appear in two runs, even with the same random seed.
        UUID uuid = UUID.nameUUIDFromBytes((batchId + ":" + index).getBytes(StandardCharsets.UTF_8));
        return new PlannedOperation(index, type, user, space, amount, uuid);
    }
}
