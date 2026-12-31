package com.kronos.benchmark.portal.service.run;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.storage.JsonFiles;
import java.nio.file.Path;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * The part of {@code result.json} that everybody may read once its owner shares the report. Only what is named here is
 * copied, so a field that is added to the results later stays private until somebody adds it here.
 *
 * <p>Left out: the address, the batch IDs, the entries that broke a rule, the HTTP status of errors, and every text that
 * can quote an answer of the application (problems, notes, details of the cleanup, and why a check could not be judged).
 * Also the login check of older results. Texts that are copied are written by Kronos, except for the name of the
 * application.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class SharedResult {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final String NOT_JUDGED = "Evidence is missing. The owner of the report can see the details";

    static byte[] of(Path file) {
        return JsonMappers.standard().writerWithDefaultPrettyPrinter()
                .writeValueAsBytes(of(JsonFiles.read(file, JsonNode.class)));
    }

    static ObjectNode of(JsonNode result) {
        ObjectNode shared = JSON.objectNode();
        copy(result, shared, "schemaVersion", "runId", "preset", "startedAt", "finishedAt", "verdict", "provisional",
                "cancelled");
        shared.put("shared", true);
        if (result.has("benchmark")) {
            copy(result.path("benchmark"), shared.putObject("benchmark"), "id", "version");
        }
        copy(result.path("application"), shared.putObject("application"), "id", "name");
        ArrayNode reasons = shared.putArray("provisionalReasons");
        result.path("provisionalReasons").forEach(reason -> addValue(reasons, reason));
        shared.set("limits", numbers(result.path("limits")));
        shared.putArray("problems");
        ArrayNode executions = shared.putArray("executions");
        result.path("executions").forEach(execution -> executions.add(execution(execution)));
        return shared;
    }

    private static ObjectNode execution(JsonNode execution) {
        ObjectNode shared = JSON.objectNode();
        ObjectNode workload = numbers(execution.path("workload"));
        copy(execution.path("workload"), workload, "id", "type");
        shared.set("workload", workload);
        copy(execution, shared, "verdict", "correctness");
        for (String name : new String[] {"planned", "metrics", "matching", "preparation", "generator"}) {
            JsonNode part = execution.path(name);
            if (part.isObject()) {
                shared.set(name, name.equals("metrics") ? withoutStatuses(numbers(part)) : numbers(part));
            } else if (part.isNull()) {
                shared.putNull(name);
            }
        }
        ArrayNode checks = shared.putArray("checks");
        execution.path("checks").forEach(check -> {
            ObjectNode copied = checks.addObject();
            copy(check, copied, "id", "group", "status", "description", "expected", "actual", "evidence",
                    "offenderCount", "hint");
            if ("INCOMPLETE".equals(check.path("status").asString())) {
                // Says what was wrong with the evidence, and quotes the audit for it.
                copied.put("actual", NOT_JUDGED);
            }
            copied.putArray("offenders");
        });
        shared.putNull("cleanup");
        shared.putArray("notes");
        return shared;
    }

    /** How an application answers in an error is for the people with a role on it, like the messages of its problems. */
    private static ObjectNode withoutStatuses(ObjectNode metrics) {
        metrics.path("total").asObjectOpt().ifPresent(total -> total.remove("errorStatuses"));
        metrics.path("byOperation").forEach(operation ->
                operation.asObjectOpt().ifPresent(own -> own.remove("errorStatuses")));
        return metrics;
    }

    private static void copy(JsonNode from, ObjectNode to, String... names) {
        for (String name : names) {
            JsonNode value = from.path(name);
            if (value.isValueNode()) {
                to.set(name, value);
            }
        }
    }

    private static void addValue(ArrayNode to, JsonNode value) {
        if (value.isValueNode()) {
            to.add(value);
        }
    }

    /** The whole part, but only its numbers and flags: those cannot quote anything. */
    private static ObjectNode numbers(JsonNode part) {
        ObjectNode copy = JSON.objectNode();
        part.properties().forEach(entry -> {
            JsonNode value = numbersOnly(entry.getValue());
            if (value != null) {
                copy.set(entry.getKey(), value);
            }
        });
        return copy;
    }

    private static JsonNode numbersOnly(JsonNode value) {
        if (value.isObject()) {
            return numbers(value);
        }
        if (value.isArray()) {
            ArrayNode copy = JSON.arrayNode();
            value.forEach(item -> {
                JsonNode kept = numbersOnly(item);
                if (kept != null) {
                    copy.add(kept);
                }
            });
            return copy;
        }
        return value.isNumber() || value.isBoolean() || value.isNull() ? value : null;
    }
}
