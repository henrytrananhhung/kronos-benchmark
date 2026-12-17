package com.kronos.benchmark.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

class ContractSchemasTest {

    private static final String BASE = "https://kronos-benchmark.local/schemas/";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final SchemaRegistry REGISTRY = SchemaRegistry.withDefaultDialect(
            SpecificationVersion.DRAFT_2020_12,
            builder -> builder.schemas(Map.of(
                    BASE + "participant-configuration.schema.json", resource("schemas/participant-configuration.schema.json"),
                    BASE + "management-api.schema.json", resource("schemas/management-api.schema.json"),
                    BASE + "run-files.schema.json", resource("schemas/run-files.schema.json"))));

    @ParameterizedTest
    @ValueSource(strings = {"standard-seed.json", "custom-seed.json", "custom-api.json", "asynchronous.json",
        "mock-async.json", "mock-hybrid.json", "no-login.json", "no-authentication.json"})
    @DisplayName("published examples are valid")
    void examplesAreValid(String example) {
        assertThat(validate("participant-configuration.schema.json", resource("examples/" + example))).isEmpty();
    }

    /** Each row changes one value of a valid example. The error must point at the changed place. */
    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /specVersion                             | "2"                                   | /specVersion
            /application/baseUrl                     | "ftp://app"                           | /application/baseUrl
            /application/baseUrl                     | "http://user:secret@app"              | /application/baseUrl
            /application/token                       | "secret"                              | /application
            /managementAuth/type                     | "API_KEY"                             | /managementAuth
            /managementAuth/type                     | "none"                                | /managementAuth/type
            /managementAuth                          | {}                                    | /managementAuth
            /managementAuth                          | {"type":"NONE","header":"X-Key"}      | /managementAuth/header
            /managementPaths                         | {"seed":"bench/seed"}                 | /managementPaths/seed
            /managementPaths                         | {"audit":"//other-host/audit"}        | /managementPaths/audit
            /managementPaths                         | {"cleanup":"http://other-host/x"}     | /managementPaths/cleanup
            /managementPaths                         | {"cleanup":"/x?key=1"}                | /managementPaths/cleanup
            /managementPaths                         | {"reset":"/x"}                        | /managementPaths
            /money/decimals                          | -1                                    | /money/decimals
            /operations/reserve/path                 | "//other-host/api"                    | /operations/reserve/path
            /operations/reserve/path                 | "http://other-host/api"               | /operations/reserve/path
            /operations/reserve/outcomes             | []                                    | /operations/reserve/outcomes
            /operations/reserve/outcomes/1           | {"as":"REJECTED","status":[409]}      | /operations/reserve/outcomes/1
            /operations/reserve/outcomes/0/as        | "OK"                                  | /operations/reserve/outcomes/0/as
            /operations/reserve/correlation          | {"from":"response.body"}              | /operations/reserve/correlation
            /operations/reserve/correlation/path     | "reservationId"                       | /operations/reserve/correlation/path
            /operations/reserve/publicAccess         | "true"                                | /operations/reserve/publicAccess
            /operations/reserve/script               | "return 1"                            | /operations/reserve
            /operations/spaces/board                 | null                                  | /operations/spaces/board
            """)
    @DisplayName("a broken configuration is refused at the right place")
    void brokenConfigurationIsRefused(String pointer, String value, String expectedLocation) {
        JsonNode configuration = JSON.readTree(resource("examples/standard-seed.json"));
        set(configuration, pointer, JSON.readTree(value));

        List<Error> errors = validate("participant-configuration.schema.json", configuration.toString());

        assertThat(errors).extracting(error -> error.getInstanceLocation().toString()).contains(expectedLocation);
    }

    @Test
    @DisplayName("a missing operation is refused")
    void missingOperationIsRefused() {
        JsonNode configuration = JSON.readTree(resource("examples/standard-seed.json"));
        ((ObjectNode) configuration.at("/operations")).remove("deposit");

        assertThat(validate("participant-configuration.schema.json", configuration.toString()))
                .singleElement()
                .satisfies(error -> assertThat(error.getProperty()).isEqualTo("deposit"));
    }

    @Test
    @DisplayName("audit items are checked against their section")
    void auditItemsAreCheckedAgainstTheirSection() {
        String charge = """
                {"batchId":"b-000001","section":"%s","nextCursor":null,
                 "items":[{"chargeId":"c1","userId":1001,"reservationId":"r1","amountMinor":1000}]}""";

        assertThat(validate("management-api.schema.json#/$defs/AuditPage", charge.formatted("charges"))).isEmpty();
        assertThat(validate("management-api.schema.json#/$defs/AuditPage", charge.formatted("reservations"))).isNotEmpty();
    }

    @Test
    @DisplayName("audit amounts must be whole minor units")
    void auditAmountsAreWholeNumbers() {
        String page = """
                {"batchId":"b-000001","section":"charges","nextCursor":null,
                 "items":[{"chargeId":"c1","userId":"1001","reservationId":"r1","amountMinor":10.5}]}""";

        assertThat(validate("management-api.schema.json#/$defs/AuditPage", page))
                .extracting(error -> error.getInstanceLocation().toString())
                .contains("/items/0/amountMinor");
    }

    @Test
    @DisplayName("every schema reference in the OpenAPI file exists")
    void openApiReferencesExist() {
        JsonNode openApi = YAMLMapper.builder().build().readTree(resource("openapi/management-api.yaml"));
        JsonNode schemas = JSON.readTree(resource("schemas/management-api.schema.json"));

        assertThat(openApi.path("openapi").asString()).isEqualTo("3.1.0");
        assertThat(new TreeSet<>(openApi.path("paths").propertyNames()))
                .containsExactly("/api/audit", "/api/cleanup", "/api/seed");
        assertThat(openApi.findValuesAsString("$ref")).isNotEmpty().allSatisfy(reference -> {
            String[] parts = reference.split("#", 2);
            JsonNode target = parts[0].isEmpty() ? openApi : schemas;
            assertThat(target.at(parts[1]).isMissingNode()).as(reference).isFalse();
        });
    }

    private static void set(JsonNode root, String pointer, JsonNode value) {
        int slash = pointer.lastIndexOf('/');
        JsonNode parent = root.at(pointer.substring(0, slash));
        String name = pointer.substring(slash + 1);
        if (parent instanceof ObjectNode object) {
            object.set(name, value);
        } else {
            parent.asArray().set(Integer.parseInt(name), value);
        }
    }

    private static List<Error> validate(String location, String json) {
        Schema schema = REGISTRY.getSchema(SchemaLocation.of(BASE + location));
        return schema.validate(json, InputFormat.JSON);
    }

    private static String resource(String name) {
        try (InputStream stream = ContractSchemasTest.class.getResourceAsStream("/kronos/" + name)) {
            if (stream == null) {
                throw new IllegalArgumentException("Missing resource " + name);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
