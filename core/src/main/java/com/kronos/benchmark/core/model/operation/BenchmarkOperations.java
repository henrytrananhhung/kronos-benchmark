package com.kronos.benchmark.core.model.operation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The operations of a benchmark.
 *
 * @param all    in the order of plans, files and pages. The order decides which plan a random seed gives
 * @param race   what every user sends once in a race. It competes for the spaces, so it needs {@code Input.SPACE}
 * @param warmUp what opens the connections before the measurement. It only reads
 */
public record BenchmarkOperations(List<BenchmarkOperation> all, BenchmarkOperation race, BenchmarkOperation warmUp) {

    public BenchmarkOperations {
        all = List.copyOf(all);
    }

    public List<String> ids() {
        return all.stream().map(BenchmarkOperation::id).toList();
    }

    public BenchmarkOperation get(String id) {
        return all.stream().filter(operation -> operation.id().equals(id)).findFirst().orElseThrow();
    }

    /** One number for each operation, in this order. */
    public Map<String, Integer> byId(int... numbers) {
        if (numbers.length != all.size()) {
            throw new IllegalArgumentException("Give one number for each of " + ids());
        }
        Map<String, Integer> byId = new LinkedHashMap<>();
        for (int i = 0; i < numbers.length; i++) {
            byId.put(all.get(i).id(), numbers[i]);
        }
        return byId;
    }

    /** For messages, for example "reservations, spaces and deposits". */
    public String inWords() {
        List<String> words = all.stream().map(BenchmarkOperation::plural).toList();
        return words.stream().limit(words.size() - 1).collect(Collectors.joining(", ")) + " and " + words.getLast();
    }
}
