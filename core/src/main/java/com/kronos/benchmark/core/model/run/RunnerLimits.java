package com.kronos.benchmark.core.model.run;

import com.kronos.benchmark.core.exception.InvalidOptionsException;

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
