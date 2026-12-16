package com.kronos.benchmark.worker.plan;

import com.kronos.benchmark.core.model.operation.OperationType;
import com.kronos.benchmark.core.model.run.OperationCounts;
import com.kronos.benchmark.core.model.run.OperationMix;
import com.kronos.benchmark.core.model.run.Workload;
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
 *
 * <p>The operation types follow the mix of the workload, see {@link OperationMix}. Every complete group of the mix is
 * shuffled on its own, so each second has nearly the same shares. The operations of a last, incomplete group are
 * shuffled once. For the 70/20/10 mix and a number of operations that divides by 10, the plan is the same as before
 * Phase 4.2 for the same random seed.
 */
public final class OperationPlanner {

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
        OperationType[] group = workload.mix().group().toArray(OperationType[]::new);
        int complete = count - count % group.length;
        OperationType[] rest = rest(count - complete);
        for (int i = 0; i < count; i++) {
            OperationType type;
            if (i < complete) {
                int position = i % group.length;
                if (position == 0) {
                    // The same array is shuffled again, as before Phase 4.2, so that the plans stay the same.
                    Collections.shuffle(Arrays.asList(group), random);
                }
                type = group[position];
            } else {
                if (i == complete) {
                    Collections.shuffle(Arrays.asList(rest), random);
                }
                type = rest[i - complete];
            }
            int space = type == OperationType.RESERVE ? random.nextInt(workload.spaces()) : -1;
            plan.add(operation(plan.size(), type, random.nextInt(workload.users()), space));
        }
    }

    /** The operations of the last, incomplete group, by the largest remainder method of the mix. */
    private OperationType[] rest(int operations) {
        OperationCounts counts = workload.mix().remainder(operations);
        List<OperationType> rest = new ArrayList<>();
        for (OperationType type : OperationType.values()) {
            rest.addAll(Collections.nCopies(counts.of(type), type));
        }
        return rest.toArray(OperationType[]::new);
    }

    private PlannedOperation operation(int index, OperationType type, int user, int space) {
        long amount = type == OperationType.DEPOSIT ? priceMinor * (1 + random.nextInt(LARGEST_DEPOSIT)) : 0;
        // Derived from batch and index, so an ID can never appear in two runs, even with the same random seed.
        UUID uuid = UUID.nameUUIDFromBytes((batchId + ":" + index).getBytes(StandardCharsets.UTF_8));
        return new PlannedOperation(index, type, user, space, amount, uuid);
    }
}
