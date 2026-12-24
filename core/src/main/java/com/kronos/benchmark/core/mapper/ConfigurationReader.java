package com.kronos.benchmark.core.mapper;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.validator.ConfigurationValidator;
import com.kronos.benchmark.core.validator.FinishedParts;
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

    /**
     * A usable configuration.
     *
     * @param document the configuration exactly as the participant wrote it
     * @param warnings findings that do not prevent a run
     */
    public record Loaded(ParticipantConfiguration configuration, JsonNode document, List<ValidationIssue> warnings) {
    }

    /**
     * The findings about a configuration that may be unfinished.
     *
     * @param document   the configuration, or an empty object when the text is not JSON
     * @param wellFormed whether the structure is right
     * @param unfinished whether required parts are missing, and nothing else is wrong with the structure
     * @param parts      what can be used already
     */
    public record Checked(JsonNode document, boolean wellFormed, boolean unfinished, FinishedParts parts,
            List<ValidationIssue> issues) {
    }

    /** Checks a configuration without refusing it. */
    public Checked check(String json) {
        JsonNode document;
        try {
            document = parse(json);
        } catch (InvalidConfigurationException e) {
            JsonNode nothing = JsonNodeFactory.instance.objectNode();
            return new Checked(nothing, false, false, validator.check(nothing).parts(), e.issues());
        }
        ConfigurationValidator.Findings findings = validator.check(document);
        List<ValidationIssue> structure = findings.structure();
        return new Checked(document, structure.isEmpty(),
                !structure.isEmpty() && structure.stream().allMatch(issue -> issue.missing() != null),
                findings.parts(), findings.all());
    }

    public Loaded read(String json) {
        JsonNode document = parse(json);
        List<ValidationIssue> issues = validator.validate(document);
        List<ValidationIssue> errors = issues.stream().filter(ValidationIssue::isError).toList();
        if (!errors.isEmpty()) {
            throw new InvalidConfigurationException(errors);
        }
        return new Loaded(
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
