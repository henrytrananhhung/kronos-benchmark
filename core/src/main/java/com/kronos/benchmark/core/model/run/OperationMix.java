package com.kronos.benchmark.core.model.run;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.kronos.benchmark.core.exception.InvalidOptionsException;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.BenchmarkOperations;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * Shares of the business operations, in whole percent. An operation with 0% is excluded from the workload.
 *
 * <p>Allocation, the same in Java everywhere: the shares are reduced to their smallest group, for example 70/20/10 to
 * 7 + 2 + 1 = 10 operations. Every complete group holds exactly these numbers. The operations that do not fill a last
 * group are shared by the largest remainder method: each operation gets the whole part of its share, and the rest go to
 * the largest fractional parts, ties in the order of the benchmark. So the counts always add up to the scheduled
 * operations, and an operation with 0% never gets one.
 *
 * @param shares by the name of the operation. A mix that somebody wrote has any order and any names until
 *               {@link #checked} has put it in the order of the benchmark
 */
public record OperationMix(@JsonValue Map<String, Integer> shares) {

    public OperationMix {
        shares = Collections.unmodifiableMap(new LinkedHashMap<>(shares));
    }

    /** Shares in the order of the benchmark, for example 70, 20, 10. */
    public static OperationMix of(BenchmarkOperations operations, int... shares) {
        return new OperationMix(operations.byId(shares));
    }

    /** Reads numbers strictly: a fraction or a text is refused instead of being cut or converted. */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    static OperationMix read(Map<String, JsonNode> shares) {
        Map<String, Integer> read = new LinkedHashMap<>();
        shares.forEach((name, share) -> read.put(name, wholeNumber(name, share)));
        return new OperationMix(read);
    }

    private static int wholeNumber(String name, JsonNode share) {
        try {
            if (share != null && share.isNumber()) {
                return share.decimalValue().intValueExact();
            }
        } catch (ArithmeticException e) {
            // Refused below, like everything else that is no whole number.
        }
        throw new InvalidOptionsException("The share of " + name + " must be a whole number from 0 to 100");
    }

    /**
     * This mix in the order of the benchmark, which decides the plan. Refuses missing and unknown operations, shares
     * that are not whole numbers from 0 to 100, and a total other than 100.
     */
    public OperationMix checked(BenchmarkOperations operations) {
        List<String> names = operations.ids();
        shares.keySet().stream().filter(name -> !names.contains(name)).findFirst().ifPresent(name -> {
            throw new InvalidOptionsException("This benchmark has no operation \"" + name + "\". Its operations are "
                    + String.join(", ", names));
        });
        Map<String, Integer> ordered = new LinkedHashMap<>();
        for (String name : names) {
            Integer share = shares.get(name);
            if (share == null) {
                throw new InvalidOptionsException("The share of " + name + " is missing. Use 0 to leave it out");
            }
            if (share < 0 || share > 100) {
                throw new InvalidOptionsException(
                        "The share of " + name + " must be a whole number from 0 to 100, not " + share);
            }
            ordered.put(name, share);
        }
        int total = ordered.values().stream().mapToInt(Integer::intValue).sum();
        if (total != 100) {
            throw new InvalidOptionsException(
                    "The shares of " + operations.inWords() + " must add up to 100%, not " + total + "%");
        }
        return new OperationMix(ordered);
    }

    public int percentOf(BenchmarkOperation operation) {
        return shares.getOrDefault(operation.id(), 0);
    }

    /** The names of the smallest repeating group, in the order of the mix: 70/20/10 gives 7, 2 and 1. */
    public List<String> group() {
        int divisor = shares.values().stream().reduce(100, OperationMix::gcd);
        List<String> group = new ArrayList<>();
        shares.forEach((name, share) -> group.addAll(Collections.nCopies(share / divisor, name)));
        return group;
    }

    /** How many of the scheduled operations each operation gets. See the class comment. */
    public OperationCounts counts(int total) {
        int size = group().size();
        int groups = total / size;
        int divisor = 100 / size;
        Map<String, Integer> counts = new LinkedHashMap<>(remainder(total % size).counts());
        shares.forEach((name, share) -> counts.merge(name, groups * share / divisor, Integer::sum));
        return new OperationCounts(counts);
    }

    /** The operations of a last, incomplete group, by the largest remainder method. */
    public OperationCounts remainder(int operations) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, Integer> fractions = new LinkedHashMap<>();
        shares.forEach((name, share) -> {
            counts.put(name, operations * share / 100);
            fractions.put(name, operations * share % 100);
        });
        int left = operations - counts.values().stream().mapToInt(Integer::intValue).sum();
        // The sort is stable, so equal fractions keep the order of the mix.
        fractions.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(left)
                .forEach(largest -> counts.merge(largest.getKey(), 1, Integer::sum));
        return new OperationCounts(counts);
    }

    private static int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
    }
}
