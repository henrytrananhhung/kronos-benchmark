package com.kronos.benchmark.core.mapper;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.validator.ConfigurationFindings;
import com.kronos.benchmark.core.validator.ConfigurationValidator;
import com.kronos.benchmark.core.validator.InvalidConfigurationException;
import com.kronos.benchmark.core.validator.ValidationIssue;
import java.util.List;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

/** Reads a participant configuration and refuses it when it has errors. */
public final class ConfigurationReader {

    private final ConfigurationValidator validator = new ConfigurationValidator();

    /** Checks a configuration without refusing it. */
    public CheckedConfiguration check(String json) {
        JsonNode document;
        try {
            document = parse(json);
        } catch (InvalidConfigurationException e) {
            JsonNode nothing = JsonNodeFactory.instance.objectNode();
            return new CheckedConfiguration(nothing, false, false, validator.check(nothing).parts(), e.issues());
        }
        ConfigurationFindings findings = validator.check(document);
        List<ValidationIssue> structure = findings.structure();
        return new CheckedConfiguration(document, structure.isEmpty(),
                !structure.isEmpty() && structure.stream().allMatch(issue -> issue.missing() != null),
                findings.parts(), findings.all());
    }

    public LoadedConfiguration read(String json) {
        JsonNode document = parse(json);
        List<ValidationIssue> issues = validator.validate(document);
        List<ValidationIssue> errors = issues.stream().filter(ValidationIssue::isError).toList();
        if (!errors.isEmpty()) {
            throw new InvalidConfigurationException(errors);
        }
        return new LoadedConfiguration(
                JsonMappers.standard().treeToValue(document, ParticipantConfiguration.class), document, issues);
    }

    private static JsonNode parse(String json) {
        try {
            // Without this check, a repeated field silently replaces the first one.
            return JsonMappers.standard().reader().with(StreamReadFeature.STRICT_DUPLICATE_DETECTION).readTree(json);
        } catch (JacksonException e) {
            String place = e.getLocation() == null ? ""
                    : " at line " + e.getLocation().getLineNr() + ", column " + e.getLocation().getColumnNr();
            throw new InvalidConfigurationException(List.of(
                    ValidationIssue.error("", "This is not valid JSON" + place + ": " + e.getOriginalMessage(), null)));
        }
    }
}
