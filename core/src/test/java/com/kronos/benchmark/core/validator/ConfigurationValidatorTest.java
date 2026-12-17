package com.kronos.benchmark.core.validator;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.Examples;
import com.kronos.benchmark.core.mapper.JsonMappers;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

class ConfigurationValidatorTest {

    private final ConfigurationValidator validator = new ConfigurationValidator();

    @ParameterizedTest
    @ValueSource(strings = {"standard-seed", "custom-seed", "custom-api", "asynchronous", "mock-async", "mock-hybrid",
        "no-login", "no-authentication"})
    void acceptsThePublishedExamples(String example) {
        assertThat(validator.validate(JsonMappers.standard().readTree(Examples.text(example)))).isEmpty();
    }

    /** Each row breaks one rule of the custom seed example. */
    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /operations/reserve/body/vehicleId      | "{{user.data.plate}}"         | /operations/reserve/body                       | not mapped
            /operations/reserve/body/vehicleId      | "{{user.headers.Authorization}}" | /operations/reserve/body                    | not a known variable
            /operations/reserve/body/vehicleId      | "{{deposit.amount}}"          | /operations/reserve/body                       | not a known variable
            /operations/reserve/body/vehicleId      | "{{user.id+1}}"               | /operations/reserve/body                       | not a valid placeholder
            /operations/reserve/body/spaceId        | 12                            | /operations/reserve                            | which space
            /operations/reserve/outcomes/0/status   | [503]                         | /operations/reserve/outcomes/0/status          | cannot mean SUCCESS
            /operations/reserve/outcomes/1/status   | [429]                         | /operations/reserve/outcomes/1/status          | cannot mean REJECTED
            /operations/reserve/outcomes/1/reason   | "OTHER"                       | /operations/reserve/outcomes                   | space taken
            /operations/reserve/outcomes/0/as       | "CAPACITY_ERROR"              | /operations/reserve/outcomes                   | successful answer
            /operations/reserve/headers             | {"Authorization":"x"}         | /operations/reserve/headers/Authorization      | protected
            /operations/reserve/headers             | {"x-benchmark-key":"x"}       | /operations/reserve/headers/x-benchmark-key    | protected
            /operations/reserve/headers             | {"Host":"other"}              | /operations/reserve/headers/Host               | protected
            /operations/reserve/headers             | {"X-Forwarded-For":"1.1.1.1"} | /operations/reserve/headers/X-Forwarded-For    | protected
            /operations/deposit/body/amount         | 25                            | /operations/deposit                            | amount
            /operations/deposit/headers             | {"Key":"{{operation.id}}"}    | /operations/deposit/headers/Key                | not a known variable
            /operations/deposit/correlation         | {"from":"request"}            | none                                           | none
            /operations/spaces/body                 | {}                            | /operations/spaces/body                        | GET
            /operations/spaces/outcomes/0           | {"as":"PENDING","status":[200]} | /operations/spaces/outcomes/0/as             | cannot be PENDING
            /managementAuth/header                  | "Cookie"                      | /managementAuth/header                         | protected
            /managementPaths/audit                  | "/internal/benchmark/reset"   | /managementPaths/cleanup                       | also the path of audit
            /managementPaths/audit                  | "/api/{{batch.id}}/audit"     | /managementPaths/audit                         | Placeholders
            /managementPaths/seed                   | "/a/../b"                     | /managementPaths/seed                          | must not contain
            /managementPaths/seed                   | "/a/%2E%2e/b"                 | /managementPaths/seed                          | must not contain
            /managementPaths/seed                   | "/a<b"                        | /managementPaths/seed                          | not allowed
            /managementPaths/seed                   | "/a%zz"                       | /managementPaths/seed                          | not allowed
            /managementPaths/seed                   | "/api/audit"                  | none                                           | none
            /operations/spaces/publicAccess         | true                          | none                                           | none
            /seed/request/body/batch                | "fixed"                       | /seed/request/body                             | batch.id
            /seed/request/body/extra                | "{{user.userId}}"             | /seed/request/body                             | not a known variable
            /seed/response/users/headers/Host       | {"path":"/id"}                | /seed/response/users/headers/Host              | protected
            """)
    void explainsEachMistakeAtItsPlace(String pointer, String value, String location, String message) {
        JsonNode configuration = JsonMappers.standard().readTree(Examples.text("custom-seed"));
        set(configuration, pointer, JsonMappers.standard().readTree(value));

        List<ValidationIssue> issues = validator.validate(configuration);

        if (location.equals("none")) {
            assertThat(issues).isEmpty();
        } else {
            assertThat(issues).anySatisfy(issue -> {
                assertThat(issue.isError()).isTrue();
                assertThat(issue.location()).isEqualTo(location);
                assertThat(issue.message()).contains(message);
            });
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            {"type":"NONE"}                          | Authorization   | protected
            {"type":"NONE"}                          | X-Benchmark-Key | none
            {"type":"API_KEY","header":"X-Benchmark-Key"} | X-Benchmark-Key | protected
            {"type":"BEARER","header":"X-Key"}       | X-Other         | not allowed here
            {"type":"NONE","header":"X-Key"}         | X-Other         | not allowed here
            """)
    void withoutAManagementKeyNoHeaderIsReservedForIt(String auth, String header, String message) {
        JsonNode configuration = JsonMappers.standard().readTree(Examples.text("no-login"));
        ((ObjectNode) configuration).set("managementAuth", JsonMappers.standard().readTree(auth));
        ((ObjectNode) configuration.at("/operations/spaces/headers")).put(header, "text");

        List<ValidationIssue> issues = validator.validate(configuration);

        if (message.equals("none")) {
            assertThat(issues).isEmpty();
        } else {
            assertThat(issues).anySatisfy(issue -> assertThat(issue.message()).contains(message));
        }
    }

    @Test
    void pendingWithoutCorrelationIsRefused() {
        JsonNode configuration = JsonMappers.standard().readTree(Examples.text("asynchronous"));
        ((ObjectNode) configuration.at("/operations/reserve")).remove("correlation");

        assertThat(validator.validate(configuration))
                .singleElement()
                .satisfies(issue -> assertThat(issue.message()).contains("correlation"));
    }

    @Test
    void missingRuleForSecondReservationIsOnlyAWarning() {
        JsonNode configuration = JsonMappers.standard().readTree(Examples.text("standard-seed"));
        ((ArrayNode) configuration.at("/operations/reserve/outcomes")).remove(2);

        assertThat(validator.validate(configuration))
                .singleElement()
                .satisfies(issue -> assertThat(issue.isError()).isFalse());
    }

    @Test
    void structuralMessagesNameTheField() {
        JsonNode configuration = JsonMappers.standard().readTree(Examples.text("standard-seed"));
        ((ObjectNode) configuration.at("/application")).remove("name");
        ((ObjectNode) configuration.at("/application")).put("apiKey", "my-secret");
        ((ObjectNode) configuration.at("/managementAuth")).put("header", "X-Key");

        assertThat(validator.validate(configuration))
                .extracting(issue -> issue.location() + ": " + issue.message())
                .contains("/application: \"name\" is missing", "/application: \"apiKey\" is not a known field",
                        "/managementAuth/header: This field is not allowed here")
                .noneMatch(text -> text.contains("my-secret"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /application/baseUrl           | "mock:8080"    | Address of the application
            /money/currency                | "usd"          | Three capital letters
            /operations/reserve/path       | "/a?b=1"       | Path below the base URL
            /managementPaths/seed          | "api/seed"     | Path without host
            /managementAuth/header         | "X Key"        | Name of an HTTP header
            /seed/response/users/userId    | "id"           | JSON Pointer
            """)
    void aWrongFormIsExplainedInWordsAndNotWithAPattern(String pointer, String value, String hint) {
        JsonNode configuration = JsonMappers.standard().readTree(Examples.text("custom-seed"));
        set(configuration, pointer, JsonMappers.standard().readTree(value));

        assertThat(validator.validate(configuration)).singleElement().satisfies(issue -> {
            assertThat(issue.location()).isEqualTo(pointer);
            assertThat(issue.message()).isEqualTo("This value does not have the expected form");
            assertThat(issue.hint()).startsWith(hint);
        });
    }

    private static void set(JsonNode root, String pointer, JsonNode value) {
        int slash = pointer.lastIndexOf('/');
        JsonNode parent = root.at(pointer.substring(0, slash));
        String name = pointer.substring(slash + 1);
        if (parent instanceof ObjectNode object) {
            object.set(name, value);
        } else {
            ((ArrayNode) parent).set(Integer.parseInt(name), value);
        }
    }

    @Test
    @DisplayName("without a login, no login header may be mapped, and none and no expiry are needed")
    void applicationWithoutLogin() {
        ObjectNode none = (ObjectNode) JsonMappers.standard().readTree(Examples.text("custom-seed"));
        none.putObject("applicationAuth").put("type", "NONE");

        assertThat(validator.validate(none)).singleElement().satisfies(issue -> {
            assertThat(issue.location()).isEqualTo("/seed/response/users/headers");
            assertThat(issue.message()).contains("need no login");
        });

        ObjectNode users = (ObjectNode) none.at("/seed/response/users");
        users.remove("headers");
        ((ObjectNode) none.at("/seed/response")).remove("credentialsExpireAt");
        assertThat(validator.validate(none)).isEmpty();
    }

    @Test
    @DisplayName("with a login, which is the default, the login headers and their expiry are required")
    void applicationWithLogin() {
        ObjectNode login = (ObjectNode) JsonMappers.standard().readTree(Examples.text("custom-seed"));
        ((ObjectNode) login.at("/seed/response/users")).remove("headers");
        ((ObjectNode) login.at("/seed/response")).remove("credentialsExpireAt");

        assertThat(validator.validate(login)).extracting(ValidationIssue::missing)
                .containsExactlyInAnyOrder("/seed/response/users/headers", "/seed/response/credentialsExpireAt");
        login.putObject("applicationAuth").put("type", "LOGIN_HEADERS");
        assertThat(validator.validate(login)).hasSize(2);
        login.putObject("applicationAuth").put("type", "SOMETIMES");
        assertThat(validator.validate(login)).extracting(ValidationIssue::location).contains("/applicationAuth/type");
    }
}
