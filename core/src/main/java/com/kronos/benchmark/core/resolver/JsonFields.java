package com.kronos.benchmark.core.resolver;

import java.util.Map;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.databind.JsonNode;

/** Reads fields by JSON Pointer and checks them against allowed values. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class JsonFields {

    /** Returns the field, or null when it does not exist. An empty pointer selects the whole document. */
    public static JsonNode find(JsonNode document, String pointer) {
        JsonNode value = pointer.isEmpty() ? document : document.at(pointer);
        return value.isMissingNode() ? null : value;
    }

    /** Whether every field has its allowed value, or one of its allowed values. */
    public static boolean matchAll(JsonNode document, Map<String, JsonNode> conditions) {
        return conditions.entrySet().stream().allMatch(condition -> {
            JsonNode actual = find(document, condition.getKey());
            return actual != null && isAllowed(actual, condition.getValue());
        });
    }

    private static boolean isAllowed(JsonNode actual, JsonNode allowed) {
        if (allowed.isArray()) {
            for (JsonNode candidate : allowed) {
                if (isEqual(actual, candidate)) {
                    return true;
                }
            }
            return false;
        }
        return isEqual(actual, allowed);
    }

    private static boolean isEqual(JsonNode left, JsonNode right) {
        // 1 and 1.0 are the same JSON number, but different Java nodes.
        return left.isNumber() && right.isNumber()
                ? left.decimalValue().compareTo(right.decimalValue()) == 0
                : left.equals(right);
    }
}
