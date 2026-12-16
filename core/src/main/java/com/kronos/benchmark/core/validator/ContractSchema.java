package com.kronos.benchmark.core.validator;

import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The published JSON Schemas. */
public enum ContractSchema {
    PARTICIPANT_CONFIGURATION("participant-configuration.schema.json"),
    SEED_RESPONSE("management-api.schema.json#/$defs/SeedResponse"),
    AUDIT_STATUS("management-api.schema.json#/$defs/AuditStatus"),
    AUDIT_PAGE("management-api.schema.json#/$defs/AuditPage"),
    CLEANUP_RESPONSE("management-api.schema.json#/$defs/CleanupResponse"),
    RUN_REQUEST("run-files.schema.json#/$defs/RunRequest"),
    RUN_SPEC("run-files.schema.json#/$defs/RunSpec"),
    RUN_STATUS("run-files.schema.json#/$defs/Status"),
    RUN_RESULT("run-files.schema.json#/$defs/Result");

    private final String location;

    ContractSchema(String location) {
        this.location = location;
    }

    /** Returns every place where the document breaks the schema. Messages never repeat values of the document. */
    public List<ValidationIssue> validate(JsonNode document) {
        return Registry.schema(location).validate(document).stream().map(ContractSchema::toIssue).distinct().toList();
    }

    private static ValidationIssue toIssue(Error error) {
        String location = error.getInstanceLocation().toString();
        String message = switch (error.getKeyword()) {
            case "required" -> "\"" + error.getProperty() + "\" is missing";
            case "additionalProperties" -> "\"" + error.getProperty() + "\" is not a known field";
            case "false" -> "This field is not allowed here";
            // The message of the library shows the regular expression, which helps nobody.
            case "pattern" -> "This value does not have the expected form";
            default -> error.getMessage().replaceFirst("^" + java.util.regex.Pattern.quote(location) + ":\\s*", "");
        };
        String missing = missing(error, location);
        if (missing != null) {
            return ValidationIssue.missing(location, message, missing);
        }
        return ValidationIssue.error(location, message,
                error.getKeyword().equals("pattern") ? Registry.description(error.getSchemaLocation()) : null);
    }

    /** The place of a part that is not there yet, or null. An empty list that needs an entry is missing as a whole. */
    private static String missing(Error error, String location) {
        return switch (error.getKeyword()) {
            case "required" -> location + "/" + error.getProperty().replace("~", "~0").replace("/", "~1");
            case "minItems", "minProperties" -> location;
            default -> null;
        };
    }

    /** Loads the schemas on first use. */
    private static final class Registry {

        private static final String BASE = "https://kronos-benchmark.local/schemas/";
        private static final SchemaRegistry REGISTRY = SchemaRegistry.withDefaultDialect(
                SpecificationVersion.DRAFT_2020_12,
                builder -> builder.schemas(Map.of(
                        BASE + "participant-configuration.schema.json", read("participant-configuration.schema.json"),
                        BASE + "management-api.schema.json", read("management-api.schema.json"),
                        BASE + "run-files.schema.json", read("run-files.schema.json"))));

        private static final JsonMapper JSON = JsonMapper.shared();

        /** What the schema says about the value that a rule belongs to, or null. */
        private static String description(SchemaLocation rule) {
            String document = rule.getAbsoluteIri().toString().substring(BASE.length());
            JsonNode schema = JSON.readTree(read(document));
            for (int i = 0; i < rule.getFragment().getNameCount() - 1; i++) {
                Object name = rule.getFragment().getElement(i);
                schema = name instanceof Integer index ? schema.path(index) : schema.path(name.toString());
            }
            return schema.path("description").asString(null);
        }

        private static Schema schema(String location) {
            return REGISTRY.getSchema(SchemaLocation.of(BASE + location));
        }

        private static String read(String file) {
            try (InputStream stream = ContractSchema.class.getResourceAsStream("/kronos/schemas/" + file)) {
                if (stream == null) {
                    throw new IllegalStateException("Schema " + file + " is not on the class path");
                }
                return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
