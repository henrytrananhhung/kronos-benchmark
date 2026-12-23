package com.kronos.benchmark.core.model.run;

import com.kronos.benchmark.core.exception.InvalidOptionsException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * Turns a preset and its options into the exact executions of a run. The worker plans with these workloads, and the
 * portal shows them before a start, so both always agree.
 *
 * <p>Three kinds of numbers are kept apart: the official requirements in {@link ParkingBenchmark}, which never change;
 * the recommended settings, which are only defaults; and the {@link RunnerLimits}, which protect the computer that
 * runs the load and are no business requirement.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Workloads {

    /**
     * What the official sustained preset runs unless the number is changed: one execution, which meets the requirement.
     * For reproducibility Kronos recommends two independent executions; the preset keeps one so that its plan does not
     * change (decisions 51 and 105).
     */
    public static final int RECOMMENDED_EXECUTIONS = 1;
    /**
     * Recommended, not required: start with the official minimum and let k6 add virtual users up to 4,000. Not yet
     * measured with the full load. Phase 3 delivered 270,000 of 270,000 operations with 4,000 from the start.
     */
    public static final int RECOMMENDED_PRE_ALLOCATED_VUS = ParkingBenchmark.MIN_PRE_ALLOCATED_VUS;
    public static final int RECOMMENDED_MAX_VUS = 4_000;
    /** Recommended, not required. */
    public static final OperationMix RECOMMENDED_MIX = ParkingBenchmark.STANDARD_MIX;

    /** Defaults of a custom benchmark: the size of the trial, and the official race. */
    public static final int CUSTOM_USERS = ParkingBenchmark.TRIAL_USERS;
    public static final int CUSTOM_RATE = ParkingBenchmark.TRIAL_RATE;
    public static final int CUSTOM_SECONDS = ParkingBenchmark.TRIAL_SECONDS;
    public static final int CUSTOM_RACE_USERS = ParkingBenchmark.RACE_USERS;

    /** Limits of the local runner. */
    public static final RunnerLimits LIMITS = new RunnerLimits(5_000, 1_500, 600, 270_000, 10_000, 5);

    /** The executions of a run, in their order. Refuses options that the preset does not allow. */
    public static List<Workload> of(Preset preset, RunOptions options) {
        RunOptions chosen = options == null ? RunOptions.DEFAULTS : options;
        chosen.check(preset);
        List<Workload> workloads = switch (preset) {
            case TRIAL -> List.of(trial());
            case RACE -> List.of(Workload.race(ParkingBenchmark.RACE_USERS));
            case SUSTAINED -> officialSustained(chosen);
            case FULL -> {
                List<Workload> all = new ArrayList<>();
                all.add(Workload.race(ParkingBenchmark.RACE_USERS));
                all.addAll(officialSustained(chosen));
                yield List.copyOf(all);
            }
            case CUSTOM -> custom(chosen);
        };
        workloads.forEach(LIMITS::check);
        return workloads;
    }

    /** The fixed integration trial. */
    public static Workload trial() {
        int largest = 2 * ParkingBenchmark.TRIAL_RATE;
        return Workload.trial(ParkingBenchmark.TRIAL_USERS, ParkingBenchmark.TRIAL_RATE, ParkingBenchmark.TRIAL_SECONDS,
                Math.min(largest, Math.max(10, ParkingBenchmark.TRIAL_RATE)), largest);
    }

    private static List<Workload> officialSustained(RunOptions options) {
        Integer pre = options.preAllocatedVUs();
        Integer max = options.maxVUs();
        int largest = max != null ? max : Math.max(RECOMMENDED_MAX_VUS, pre == null ? 0 : pre);
        int start = pre != null ? pre : Math.min(RECOMMENDED_PRE_ALLOCATED_VUS, largest);
        if (start < ParkingBenchmark.MIN_PRE_ALLOCATED_VUS) {
            throw new InvalidOptionsException("An official sustained benchmark needs at least "
                    + ParkingBenchmark.MIN_PRE_ALLOCATED_VUS + " pre-allocated virtual users");
        }
        OperationMix mix = mix(options, RECOMMENDED_MIX);
        return sustained(or(options.executions(), RECOMMENDED_EXECUTIONS), number -> Workload.sustained(
                "sustained-" + number, ParkingBenchmark.SUSTAINED_USERS, ParkingBenchmark.SUSTAINED_RATE,
                ParkingBenchmark.SUSTAINED_SECONDS, start, largest, mix));
    }

    private static List<Workload> custom(RunOptions options) {
        if (options.shape() == Workload.Type.RACE) {
            return List.of(Workload.race(or(options.users(), CUSTOM_RACE_USERS)));
        }
        int rate = or(options.ratePerSecond(), CUSTOM_RATE);
        Integer pre = options.preAllocatedVUs();
        int largest = options.maxVUs() != null ? options.maxVUs() : Math.max(2 * rate, pre == null ? 0 : pre);
        int start = pre != null ? pre : Math.min(largest, Math.max(10, rate));
        OperationMix mix = mix(options, ParkingBenchmark.STANDARD_MIX);
        int users = or(options.users(), CUSTOM_USERS);
        int seconds = or(options.durationSeconds(), CUSTOM_SECONDS);
        return sustained(or(options.executions(), 1),
                number -> Workload.sustained("sustained-" + number, users, rate, seconds, start, largest, mix));
    }

    private static List<Workload> sustained(int executions, IntFunction<Workload> execution) {
        return IntStream.rangeClosed(1, executions).mapToObj(execution).toList();
    }

    /** The only place where a chosen mix enters a plan, so every plan has the order of the benchmark. */
    private static OperationMix mix(RunOptions options, OperationMix defaultMix) {
        return options.mix() == null ? defaultMix : options.mix().checked(ParkingBenchmark.OPERATIONS);
    }

    private static int or(Integer value, int defaultValue) {
        return value == null ? defaultValue : value;
    }

    /**
     * What the computer that runs the load can carry. Measured on the development laptop in Phase 3 (270,000 operations
     * of a plan, 4,000 virtual users in 2.1 GB); not a business requirement, and not a judgement of the application.
     */
    public record RunnerLimits(
            int users, int ratePerSecond, int durationSeconds, int operationsPerExecution, int virtualUsers,
            int executions) {

        void check(RunOptions options) {
            below(options.users(), users, "test users");
            below(options.ratePerSecond(), ratePerSecond, "operations per second");
            below(options.durationSeconds(), durationSeconds, "seconds");
            below(options.preAllocatedVUs(), virtualUsers, "pre-allocated virtual users");
            below(options.maxVUs(), virtualUsers, "virtual users");
            below(options.executions(), executions, "executions");
        }

        void check(Workload workload) {
            below(workload.users(), users, "test users");
            below(workload.maxVUs(), virtualUsers, "virtual users");
            if (!workload.isRace() && workload.scheduledOperations() > operationsPerExecution) {
                throw new InvalidOptionsException("This runner plans at most " + operationsPerExecution
                        + " operations per execution, but " + workload.ratePerSecond() + " per second for "
                        + workload.durationSeconds() + " s are " + workload.scheduledOperations()
                        + ". Lower the rate or the duration");
            }
        }

        private static void below(Integer value, int limit, String name) {
            if (value != null && value > limit) {
                throw new InvalidOptionsException(
                        "This runner allows at most " + limit + " " + name + ", not " + value);
            }
        }
    }
}
