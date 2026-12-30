package com.kronos.benchmark.core.model.run;

import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.BenchmarkOperations;
import com.kronos.benchmark.core.model.operation.OperationInput;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * The official requirements of the benchmark project "Parking Reservation", in one place. Kronos administrators define
 * them; participants only describe how Kronos reaches their application.
 *
 * <p>What is not here: recommended settings and the limits of the runner, which are no requirements, see
 * {@link Workloads}; the correctness rules, see the worker's verifiers.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ParkingBenchmark {

    /**
     * Written into every run. Increase the version when a requirement, an operation or a correctness rule changes.
     * Version 2 changed only the rules for work that an application accepts first and finishes later. Version 3
     * separates business correctness from request handling (decision 103): the race judges only the stored state,
     * errors and proposed limits are reported without changing the verdict, a refusal beside an error for the same
     * space or user is left open, and a negative closing balance fails. Version 4 keeps the delivery of a constant
     * load apart from correctness (decision 105): a shortfall that k6 dropped is reported with its size, and only a
     * shortfall without evidence needs a review.
     */
    public static final BenchmarkDefinition DEFINITION = new BenchmarkDefinition("parking-reservation", "4");

    /** A user reserves one space for the fixed price. */
    public static final BenchmarkOperation RESERVE =
            new BenchmarkOperation("reserve", "reservations", Set.of(OperationInput.SPACE));
    /** A user looks at all spaces. */
    public static final BenchmarkOperation READ_SPACES =
            new BenchmarkOperation("spaces", "spaces", Set.of());
    /** A user adds money to the account. */
    public static final BenchmarkOperation DEPOSIT =
            new BenchmarkOperation("deposit", "deposits", Set.of(OperationInput.AMOUNT));
    /** Never change this order: it decides the plan of a random seed. */
    public static final BenchmarkOperations OPERATIONS =
            new BenchmarkOperations(List.of(RESERVE, READ_SPACES, DEPOSIT), RESERVE, READ_SPACES);

    /** Always 80 spaces, numbered 1 to 80. */
    public static final int SPACES = 80;

    /** The price of every reservation in an official benchmark: USD 10.00. A trial may use any price. */
    public static final String CURRENCY = "USD";
    public static final int DECIMALS = 2;
    public static final long PRICE_MINOR = 1_000;

    /** What every test user has at the start, in whole units of the currency, unless a run asks for another amount. */
    public static final BigDecimal OPENING_BALANCE = BigDecimal.valueOf(100);

    /** Race: distinct users, each with one virtual user and one reservation. */
    public static final int RACE_USERS = 1_000;

    /** Sustained benchmark: operations per second. */
    public static final int SUSTAINED_RATE = 1_500;
    /** Sustained benchmark: measured seconds per execution. */
    public static final int SUSTAINED_SECONDS = 180;
    /** Sustained benchmark: test users per execution. */
    public static final int SUSTAINED_USERS = 5_000;
    /** Sustained benchmark: the smallest pool of virtual users at the start. */
    public static final int MIN_PRE_ALLOCATED_VUS = 1_500;
    /** Sustained benchmark: the smallest share of reservations. */
    public static final int MIN_RESERVE_PERCENT = 70;

    /** Every race: reservations only. */
    public static final OperationMix RACE_MIX = OperationMix.of(OPERATIONS, 100, 0, 0);
    /**
     * 70% reservations, 20% reads and 10% deposits. Fixed for the trial, recommended for the official sustained
     * benchmark, and the meaning of a constant load without a stored mix, so it never changes.
     */
    public static final OperationMix STANDARD_MIX = OperationMix.of(OPERATIONS, 70, 20, 10);

    /** The fixed integration trial, which is never official. */
    public static final int TRIAL_USERS = 50;
    public static final int TRIAL_RATE = 20;
    public static final int TRIAL_SECONDS = 15;
}
