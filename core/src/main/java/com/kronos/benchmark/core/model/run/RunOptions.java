package com.kronos.benchmark.core.model.run;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kronos.benchmark.core.exception.InvalidOptionsException;
import java.math.BigDecimal;
import java.util.stream.Stream;

/**
 * What the operator may choose for a run. Null means the default.
 *
 * @param preAllocatedVUs virtual users at the start
 * @param maxVUs          largest number of virtual users. Capacity of the generator, not a limit for the application
 * @param openingBalance  money of every test user, in whole units of the currency
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RunOptions(
        Integer users,
        Integer ratePerSecond,
        Integer durationSeconds,
        Integer preAllocatedVUs,
        Integer maxVUs,
        BigDecimal openingBalance) {

    public static final RunOptions DEFAULTS = new RunOptions(null, null, null, null, null, null);

    /** Official presets are fixed, so only a trial may change the load. */
    public void check(Preset preset) {
        if (preset.isOfficial()
                && Stream.of(users, ratePerSecond, durationSeconds, preAllocatedVUs).anyMatch(value -> value != null)) {
            throw new InvalidOptionsException("Users, rate, duration and pre-allocated virtual users are only for the "
                    + "trial preset. The official presets are fixed");
        }
        if (preset == Preset.RACE && maxVUs != null) {
            throw new InvalidOptionsException("The number of virtual users has no meaning for a race. "
                    + "Every user has exactly one virtual user");
        }
        if (Stream.of(users, ratePerSecond, durationSeconds, preAllocatedVUs, maxVUs)
                .anyMatch(value -> value != null && value < 1)) {
            throw new InvalidOptionsException("Users, rate, duration and virtual users must be at least 1");
        }
        if (preAllocatedVUs != null && maxVUs != null && preAllocatedVUs > maxVUs) {
            throw new InvalidOptionsException(
                    "There must not be more pre-allocated virtual users than the largest number of virtual users");
        }
        if (openingBalance != null && openingBalance.signum() <= 0) {
            throw new InvalidOptionsException("The opening balance must be positive");
        }
    }
}
