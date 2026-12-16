package com.kronos.benchmark.worker.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * One load test.
 *
 * @param warmUpSeconds   RACE: time for opening connections before the common start. SUSTAINED: reads before measuring
 * @param preAllocatedVUs size of the k6 pool at the start. Capacity of the generator, never a limit for the application
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Workload(
        String id,
        Type type,
        int users,
        int spaces,
        Integer ratePerSecond,
        Integer durationSeconds,
        int warmUpSeconds,
        Integer warmUpRatePerSecond,
        int preAllocatedVUs,
        int maxVUs) {

    public enum Type {
        RACE,
        SUSTAINED
    }

    public static final int SPACES = 80;

    public static Workload race() {
        return new Workload("race", Type.RACE, 1_000, SPACES, null, null, 20, null, 1_000, 1_000);
    }

    public static Workload sustained(String id, int virtualUsers) {
        return new Workload(id, Type.SUSTAINED, 5_000, SPACES, 1_500, 180, 20, 100, virtualUsers, virtualUsers);
    }

    public static Workload trial(int users, int rate, int seconds, int preAllocated, int max) {
        return new Workload("trial", Type.SUSTAINED, users, SPACES, rate, seconds, 3, Math.min(rate, 10),
                preAllocated, max);
    }

    @JsonIgnore
    public boolean isRace() {
        return type == Type.RACE;
    }

    /**
     * Operations that open connections and are not measured. They only read. Under constant load the first one starts
     * after one interval, so the one at the end of the warm-up is already the first measured operation.
     */
    public int warmUpOperations() {
        return isRace() ? users : Math.max(0, warmUpSeconds * warmUpRatePerSecond - 1);
    }

    /** Operations that should be sent in the measured part. */
    public int scheduledOperations() {
        return isRace() ? users : ratePerSecond * durationSeconds;
    }
}
