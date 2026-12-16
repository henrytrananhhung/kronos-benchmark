package com.kronos.benchmark.core.model.run;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * One execution: a race or a constant load.
 *
 * @param warmUpSeconds   RACE: time for opening connections before the common start. SUSTAINED: reads before measuring
 * @param preAllocatedVUs size of the k6 pool at the start. Capacity of the generator, never a limit for the application
 * @param mix             shares of the measured operations. Files written before Phase 4.2 have none: a race then means
 *                        reservations only, and a constant load 70/20/10, which was the only mix at that time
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
        int maxVUs,
        OperationMix mix) {

    public enum Type {
        RACE,
        SUSTAINED
    }

    /** The parking contract: always 80 spaces, numbered 1 to 80. */
    public static final int SPACES = 80;
    /** From this rate on, a constant load warms up like the official one: 20 s at 100 reads per second. */
    private static final int LARGE_RATE = 100;

    public Workload {
        if (mix == null) {
            mix = type == Type.RACE ? OperationMix.RESERVATIONS_ONLY : OperationMix.STANDARD;
        }
    }

    /** Every user has one virtual user and sends one reservation, all at the same moment. */
    public static Workload race(int users) {
        return new Workload("race", Type.RACE, users, SPACES, null, null, 20, null, users, users,
                OperationMix.RESERVATIONS_ONLY);
    }

    /**
     * A constant load. A large one warms up for 20 s at 100 reads per second, as the official benchmark does; a small
     * one for 3 s at up to 10 reads per second, as the integration trial does.
     */
    public static Workload sustained(
            String id, int users, int rate, int seconds, int preAllocated, int max, OperationMix mix) {
        boolean large = rate >= LARGE_RATE;
        return new Workload(id, Type.SUSTAINED, users, SPACES, rate, seconds, large ? 20 : 3,
                large ? LARGE_RATE : Math.min(rate, 10), preAllocated, max, mix);
    }

    /** A small constant load with the standard mix, the shape of the integration trial. */
    public static Workload trial(int users, int rate, int seconds, int preAllocated, int max) {
        return sustained("trial", users, rate, seconds, preAllocated, max, OperationMix.STANDARD);
    }

    @JsonIgnore
    public boolean isRace() {
        return type == Type.RACE;
    }

    /**
     * Operations that open connections and are not measured. They only read the parking spaces, also when the measured
     * mix has no reads. Under constant load the first one starts after one interval, so the one at the end of the
     * warm-up is already the first measured operation.
     */
    public int warmUpOperations() {
        return isRace() ? users : Math.max(0, warmUpSeconds * warmUpRatePerSecond - 1);
    }

    /** Operations that should be sent in the measured part. */
    public int scheduledOperations() {
        return isRace() ? users : ratePerSecond * durationSeconds;
    }

    /** The measured operations of each kind. */
    public OperationCounts planned() {
        return mix.counts(scheduledOperations());
    }
}
