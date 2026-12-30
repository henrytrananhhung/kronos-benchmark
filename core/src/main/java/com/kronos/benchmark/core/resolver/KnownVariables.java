package com.kronos.benchmark.core.resolver;

import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.OperationInput;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Names of the variables that templates may use. Fields below user.data and space.data depend on the seed answer. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class KnownVariables {

    public static final String USER_DATA = "user.data.";
    public static final String SPACE_DATA = "space.data.";

    private static final List<String> COMMON =
            List.of("user.userId", "booking.date", "operation.uuid", "batch.id", "batch.runId", "money.currency");
    private static final List<String> SEED = List.of(
            "batch.id", "batch.runId", "seed.offset", "seed.count", "seed.totalUsers", "seed.requiredSpaces",
            "seed.initialBalance", "seed.initialBalanceMinor", "seed.credentialsValidUntil", "money.currency");

    /** Variables of a business request, without the fields of user.data and space.data. */
    public static List<String> of(BenchmarkOperation operation) {
        List<String> names = new ArrayList<>();
        if (operation.uses(OperationInput.SPACE)) {
            names.addAll(List.of("space.spaceId", "space.number"));
        }
        if (operation.uses(OperationInput.AMOUNT)) {
            names.addAll(List.of("deposit.amount", "deposit.amountMinor", "deposit.amountText"));
        }
        names.addAll(COMMON);
        return names;
    }

    public static List<String> ofSeedRequest() {
        return SEED;
    }
}
