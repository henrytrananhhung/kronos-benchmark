package com.kronos.benchmark.core.model.run;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kronos.benchmark.core.exception.InvalidOptionsException;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What the operator may choose for a run. Null means the default of {@link Workloads}.
 *
 * @param users           test users. Custom only: in a race, one reservation each
 * @param preAllocatedVUs virtual users at the start of a constant load
 * @param maxVUs          largest number of virtual users. Capacity of the generator, not a limit for the application
 * @param openingBalance  money of every test user, in whole units of the currency. Allowed for every preset
 * @param shape           custom only: a race or a constant load
 * @param executions      constant load only: how many executions run one after the other
 * @param mix             constant load only: shares of the operations
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RunOptions(
        Integer users,
        Integer ratePerSecond,
        Integer durationSeconds,
        Integer preAllocatedVUs,
        Integer maxVUs,
        BigDecimal openingBalance,
        Workload.Type shape,
        Integer executions,
        OperationMix mix) {

    public static final RunOptions DEFAULTS = new RunOptions(null, null, null, null, null, null, null, null, null);

    /**
     * Refuses options that the preset does not allow, and values outside the official rules or the runner's limits.
     * The defaults are checked again by {@link Workloads#of}, because only there are all numbers known.
     */
    public void check(Preset preset) {
        checkValues();
        switch (preset) {
            case TRIAL -> onlyBalance("The integration trial is fixed. Choose a custom benchmark to change the load");
            case RACE -> onlyBalance("The official race is fixed: " + ParkingBenchmark.RACE_USERS
                    + " users, one virtual user and one reservation each");
            case SUSTAINED, FULL -> checkOfficialSustained();
            case CUSTOM -> checkCustom();
        }
    }

    private void checkValues() {
        Map<String, Integer> numbers = new LinkedHashMap<>();
        numbers.put("users", users);
        numbers.put("rate", ratePerSecond);
        numbers.put("duration", durationSeconds);
        numbers.put("pre-allocated virtual users", preAllocatedVUs);
        numbers.put("largest number of virtual users", maxVUs);
        numbers.put("executions", executions);
        numbers.forEach((name, value) -> {
            if (value != null && value < 1) {
                throw new InvalidOptionsException("The " + name + " must be at least 1");
            }
        });
        if (preAllocatedVUs != null && maxVUs != null && preAllocatedVUs > maxVUs) {
            throw new InvalidOptionsException(
                    "There must not be more pre-allocated virtual users than the largest number of virtual users");
        }
        if (openingBalance != null && openingBalance.signum() <= 0) {
            throw new InvalidOptionsException("The opening balance must be positive");
        }
        if (mix != null) {
            mix.checked(ParkingBenchmark.OPERATIONS);
        }
        Workloads.LIMITS.check(this);
    }

    private void onlyBalance(String message) {
        if (users != null || ratePerSecond != null || durationSeconds != null || preAllocatedVUs != null
                || maxVUs != null || shape != null || executions != null || mix != null) {
            throw new InvalidOptionsException(message);
        }
    }

    private void checkOfficialSustained() {
        if (users != null || ratePerSecond != null || durationSeconds != null || shape != null) {
            throw new InvalidOptionsException("The official sustained benchmark always sends "
                    + ParkingBenchmark.SUSTAINED_RATE + " operations per second for "
                    + ParkingBenchmark.SUSTAINED_SECONDS + " s with " + ParkingBenchmark.SUSTAINED_USERS
                    + " test users. Choose a custom benchmark to change them");
        }
        int smallest = ParkingBenchmark.MIN_PRE_ALLOCATED_VUS;
        if (preAllocatedVUs != null && preAllocatedVUs < smallest) {
            throw new InvalidOptionsException("An official sustained benchmark needs at least " + smallest
                    + " pre-allocated virtual users");
        }
        if (maxVUs != null && maxVUs < smallest) {
            throw new InvalidOptionsException("An official sustained benchmark needs at least " + smallest
                    + " virtual users, and the largest number may not be smaller than the pre-allocated ones");
        }
        if (mix != null && mix.percentOf(ParkingBenchmark.RESERVE) < ParkingBenchmark.MIN_RESERVE_PERCENT) {
            throw new InvalidOptionsException("An official sustained benchmark needs at least "
                    + ParkingBenchmark.MIN_RESERVE_PERCENT + "% reservations. Choose a custom benchmark for "
                    + mix.percentOf(ParkingBenchmark.RESERVE) + "%");
        }
    }

    private void checkCustom() {
        if (shape == null) {
            throw new InvalidOptionsException("A custom benchmark needs a shape: a race or a constant load");
        }
        if (shape == Workload.Type.RACE && (ratePerSecond != null || durationSeconds != null || preAllocatedVUs != null
                || maxVUs != null || executions != null || mix != null)) {
            throw new InvalidOptionsException("A race has only a number of users. Every user has one virtual user and "
                    + "sends one reservation, all at the same moment");
        }
    }
}
