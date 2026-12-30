package com.kronos.benchmark.core.mapper;

import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.validator.ValidationIssue;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * A usable configuration.
 *
 * @param document the configuration exactly as the participant wrote it
 * @param warnings findings that do not prevent a run
 */
public record LoadedConfiguration(
        ParticipantConfiguration configuration, JsonNode document, List<ValidationIssue> warnings) {
}
