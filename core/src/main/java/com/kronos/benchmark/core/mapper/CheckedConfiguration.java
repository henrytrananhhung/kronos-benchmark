package com.kronos.benchmark.core.mapper;

import com.kronos.benchmark.core.validator.FinishedParts;
import com.kronos.benchmark.core.validator.ValidationIssue;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * The findings about a configuration that may be unfinished.
 *
 * @param document   the configuration, or an empty object when the text is not JSON
 * @param wellFormed whether the structure is right
 * @param unfinished whether required parts are missing, and nothing else is wrong with the structure
 * @param parts      what can be used already
 */
public record CheckedConfiguration(JsonNode document, boolean wellFormed, boolean unfinished, FinishedParts parts,
        List<ValidationIssue> issues) {
}
