package com.kronos.benchmark.core.validator;

import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * The parts of a configuration that can be used although others are missing or wrong.
 *
 * @param configuration the configuration without its unfinished parts, which are null or have their default
 * @param unfinished    JSON Pointers of the parts that were left out. A part that is optional and absent is finished
 */
public record FinishedParts(ParticipantConfiguration configuration, Set<String> unfinished) {

    private static final List<String> PARTS = parts();

    private static List<String> parts() {
        List<String> parts = new ArrayList<>(List.of("/application", "/applicationAuth", "/managementAuth", "/managementPaths", "/money",
                "/seed", "/seed/request", "/seed/response", "/operations"));
        for (BenchmarkOperation type : ParkingBenchmark.OPERATIONS.all()) {
            String operation = operation(type);
            parts.add(operation);
            parts.addAll(List.of(operation + "/outcomes", operation + "/correlation", operation + "/board"));
        }
        // The longest first, so that a finding counts for the smallest part around it.
        parts.sort(Comparator.comparingInt(String::length).reversed());
        return List.copyOf(parts);
    }

    /** Where an operation is in the configuration. */
    public static String operation(BenchmarkOperation type) {
        return "/operations/" + type.id();
    }

    /** @param structure all findings about the structure of the document */
    static FinishedParts of(JsonNode document, List<ValidationIssue> structure) {
        Set<String> unfinished = new LinkedHashSet<>();
        for (ValidationIssue issue : structure) {
            String place = issue.missing() == null ? issue.location() : issue.missing();
            PARTS.stream().filter(part -> place.equals(part) || place.startsWith(part + "/")).findFirst()
                    .ifPresent(unfinished::add);
        }
        ObjectNode usable = JsonNodeFactory.instance.objectNode();
        if (document.isObject()) {
            document.propertyStream()
                    .filter(field -> PARTS.contains("/" + field.getKey()))
                    .forEach(field -> usable.set(field.getKey(), field.getValue().deepCopy()));
        } else {
            unfinished.addAll(PARTS);
        }
        for (String part : unfinished) {
            int slash = part.lastIndexOf('/');
            if (usable.at(part.substring(0, slash)) instanceof ObjectNode parent) {
                parent.remove(part.substring(slash + 1));
            }
        }
        return new FinishedParts(
                JsonMappers.standard().treeToValue(usable, ParticipantConfiguration.class), Set.copyOf(unfinished));
    }

    /** Whether the part, or something around it, is missing or wrong. */
    public boolean isUnfinished(String part) {
        return unfinished.stream().anyMatch(other -> part.equals(other) || part.startsWith(other + "/"));
    }
}
