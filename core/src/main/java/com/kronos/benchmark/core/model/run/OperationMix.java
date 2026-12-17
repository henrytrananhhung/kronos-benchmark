package com.kronos.benchmark.core.model.run;

import com.kronos.benchmark.core.exception.InvalidOptionsException;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import java.util.ArrayList;
import java.util.List;

/**
 * Shares of the three business operations, in whole percent. An operation with 0% is excluded from the workload.
 *
 * <p>Allocation, the same in Java everywhere: the shares are reduced to their smallest group, for example 70/20/10 to
 * 7 + 2 + 1 = 10 operations. Every complete group holds exactly these numbers. The operations that do not fill a last
 * group are shared by the largest remainder method: each operation gets the whole part of its share, and the rest go to
 * the largest fractional parts, ties in the order reserve, spaces, deposit. So the counts always add up to the
 * scheduled operations, and an operation with 0% never gets one.
 */
public record OperationMix(int reserve, int spaces, int deposit) {

    /** Recommended for the official sustained benchmark, and the meaning of a workload without a stored mix. */
    public static final OperationMix STANDARD = new OperationMix(70, 20, 10);
    /** Every race. */
    public static final OperationMix RESERVATIONS_ONLY = new OperationMix(100, 0, 0);

    private static final List<BenchmarkOperation> ORDER = ParkingBenchmark.OPERATIONS.all();

    /** Refuses shares that are not whole numbers from 0 to 100 with a total of 100. */
    public void check() {
        for (BenchmarkOperation type : ORDER) {
            int share = percentOf(type);
            if (share < 0 || share > 100) {
                throw new InvalidOptionsException("The share of " + type.id()
                        + " must be a whole number from 0 to 100, not " + share);
            }
        }
        if (reserve + spaces + deposit != 100) {
            throw new InvalidOptionsException("The shares of reservations, spaces and deposits must add up to 100%, not "
                    + (reserve + spaces + deposit) + "%");
        }
    }

    public int percentOf(BenchmarkOperation type) {
        return switch (type.id()) {
            case "reserve" -> reserve;
            case "spaces" -> spaces;
            case "deposit" -> deposit;
            default -> 0;
        };
    }

    public boolean includes(BenchmarkOperation type) {
        return percentOf(type) > 0;
    }

    /** The smallest repeating group, in the order reserve, spaces, deposit: 70/20/10 gives 7, 2 and 1. */
    public List<BenchmarkOperation> group() {
        int divisor = gcd(gcd(gcd(reserve, spaces), deposit), 100);
        List<BenchmarkOperation> group = new ArrayList<>();
        for (BenchmarkOperation type : ORDER) {
            for (int i = 0; i < percentOf(type) / divisor; i++) {
                group.add(type);
            }
        }
        return group;
    }

    /** How many of the scheduled operations each operation gets. See the class comment. */
    public OperationCounts counts(int total) {
        int size = group().size();
        OperationCounts remainder = remainder(total % size);
        int groups = total / size;
        int divisor = 100 / size;
        return new OperationCounts(
                groups * reserve / divisor + remainder.reserve(),
                groups * spaces / divisor + remainder.spaces(),
                groups * deposit / divisor + remainder.deposit());
    }

    /** The operations of a last, incomplete group, by the largest remainder method. */
    public OperationCounts remainder(int operations) {
        int[] counts = new int[ORDER.size()];
        int[] fractions = new int[ORDER.size()];
        int left = operations;
        for (int i = 0; i < ORDER.size(); i++) {
            int exact = operations * percentOf(ORDER.get(i));
            counts[i] = exact / 100;
            fractions[i] = exact % 100;
            left -= counts[i];
        }
        for (; left > 0; left--) {
            int largest = 0;
            for (int i = 1; i < ORDER.size(); i++) {
                if (fractions[i] > fractions[largest]) {
                    largest = i;
                }
            }
            counts[largest]++;
            fractions[largest] = -1;
        }
        return new OperationCounts(counts[0], counts[1], counts[2]);
    }

    private static int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
    }
}
