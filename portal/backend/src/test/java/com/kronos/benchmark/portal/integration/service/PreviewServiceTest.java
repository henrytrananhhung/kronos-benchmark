package com.kronos.benchmark.portal.integration.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.validator.ValidationIssue;
import com.kronos.benchmark.portal.integration.dto.ExampleResponse;
import com.kronos.benchmark.portal.integration.dto.PreviewResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class PreviewServiceTest {

    private final PreviewService service = new PreviewService();

    private static ExampleResponse example(String id) {
        return new ExampleService().findAll().stream().filter(item -> item.id().equals(id)).findFirst().orElseThrow();
    }

    private static JsonNode json(String text) {
        return JsonMappers.standard().readTree(text);
    }

    @ParameterizedTest
    @ValueSource(strings = {"standard-seed", "custom-seed", "custom-api"})
    @DisplayName("every published example has a complete preview without login data")
    void examples(String id) {
        ExampleResponse example = example(id);

        PreviewResponse preview = service.preview(example.configuration(), example.seedResponse());

        assertThat(preview.issues()).isEmpty();
        assertThat(preview.wellFormed()).isTrue();
        assertThat(preview.saveable()).isTrue();
        assertThat(preview.normalized().problem()).isNull();
        assertThat(preview.management()).containsOnlyKeys("seed", "audit", "cleanup");
        assertThat(preview.operations()).containsOnlyKeys("reserve", "deposit", "spaces")
                .allSatisfy((name, request) -> {
                    assertThat(request.problem()).isNull();
                    assertThat(request.url()).startsWith("http://mock");
                });
        assertThat(preview.toString()).contains("[REDACTED]").doesNotContain("example-token");
    }

    @Test
    @DisplayName("values keep their JSON type, and headers show only the kind of login")
    void customSeed() {
        ExampleResponse example = example("custom-seed");

        PreviewResponse preview = service.preview(example.configuration(), example.seedResponse());

        PreviewResponse.Request reserve = preview.operations().get("reserve");
        assertThat(json(reserve.body())).isEqualTo(json("{\"vehicleId\":2001,\"spaceId\":12}"));
        assertThat(reserve.headers()).containsEntry("Authorization", "Bearer [REDACTED]");
        assertThat(reserve.variables())
                .contains(new PreviewResponse.Variable("user.data.vehicleId", "2001"),
                        new PreviewResponse.Variable("space.spaceId", "12"));
        assertThat(json(preview.operations().get("deposit").body()).path("amount").asInt()).isEqualTo(20);
        PreviewResponse.Request seed = preview.management().get("seed");
        assertThat(seed.url()).isEqualTo("http://mock-custom:8080/internal/benchmark/prepare");
        assertThat(seed.headers()).containsEntry("X-Benchmark-Key", "[REDACTED]");
        assertThat(json(seed.body()).at("/wallet/openingCents").asInt()).isEqualTo(10_000);
        assertThat(preview.management().get("audit").url()).endsWith("/internal/benchmark/facts");
        assertThat(preview.management().get("cleanup").url()).endsWith("/internal/benchmark/reset");
    }

    @Test
    @DisplayName("an https base URL stays https, with its path, in every request")
    void httpsBaseUrl() {
        ExampleResponse example = example("standard-seed");
        String configuration = example.configuration()
                .replace("\"http://mock:8080\"", "\"https://parking-test.example.com/bench\"");

        PreviewResponse preview = service.preview(configuration, example.seedResponse());

        assertThat(preview.issues()).isEmpty();
        assertThat(preview.normalized().problem()).isNull();
        assertThat(preview.management().values()).hasSize(3).allSatisfy(request ->
                assertThat(request.url()).startsWith("https://parking-test.example.com/bench/"));
        assertThat(preview.operations().values()).hasSize(3).allSatisfy(request ->
                assertThat(request.url()).startsWith("https://parking-test.example.com/bench/"));
        assertThat(preview.management().get("seed").url()).isEqualTo("https://parking-test.example.com/bench/api/seed");
    }

    @Test
    @DisplayName("the request for test data shows the numbers of a trial: 50 users, 80 spaces and USD 100")
    void trialNumbers() {
        ExampleResponse example = example("standard-seed");

        JsonNode seed = json(service.preview(example.configuration(), example.seedResponse())
                .management().get("seed").body());

        assertThat(seed.path("totalUsers").asInt()).isEqualTo(50);
        assertThat(seed.path("requiredSpaces").asInt()).isEqualTo(80);
        assertThat(seed.path("initialBalance").asInt()).isEqualTo(100);
    }

    @Test
    @DisplayName("without management authentication, the requests show no header for a key, only the fixed ones")
    void noManagementKey() {
        ExampleResponse example = example("no-authentication");

        PreviewResponse preview = service.preview(example.configuration(), example.seedResponse());

        assertThat(preview.issues()).isEmpty();
        assertThat(preview.management().values()).hasSize(3).allSatisfy(request -> assertThat(request.headers())
                .containsOnly(Map.entry("X-Kronos-Contract-Version", "1"),
                        Map.entry("Content-Type", "application/json"), Map.entry("Accept", "application/json")));
        assertThat(preview.operations().get("reserve").headers())
                .containsOnly(Map.entry("X-User-Id", "1001"), Map.entry("Content-Type", "application/json"));
        assertThat(preview.toString()).doesNotContain("[REDACTED]");
    }

    @Test
    @DisplayName("large IDs are not rounded")
    void largeNumbers() {
        ExampleResponse example = example("standard-seed");

        PreviewResponse preview = service.preview(
                example.configuration(), example.seedResponse().replace("2001", "9007199254740993"));

        assertThat(preview.operations().get("reserve").body()).contains("9007199254740993");
    }

    @Test
    @DisplayName("one mistake is explained in its place, and the other previews stay")
    void oneMistake() {
        ExampleResponse example = example("standard-seed");

        PreviewResponse preview = service.preview(
                example.configuration().replace("{{user.data.vehicleId}}", "{{user.data.plate}}"),
                example.seedResponse());

        assertThat(preview.operations().get("reserve").problem()).contains("user.data.plate");
        assertThat(preview.operations().get("deposit").problem()).isNull();
    }

    @Test
    @DisplayName("a mistake in the meaning keeps the structure right, and My App would still save it")
    void meaningOnly() {
        ObjectNode configuration = (ObjectNode) json(example("standard-seed").configuration());
        configuration.set("managementPaths", json("{\"seed\":\"/api/x\",\"audit\":\"/api/x\"}"));

        PreviewResponse preview = service.preview(configuration.toString(), "");

        assertThat(preview.issues()).extracting(ValidationIssue::message).anyMatch(m -> m.contains("also the path"));
        assertThat(preview.wellFormed()).isTrue();
        assertThat(preview.saveable()).isTrue();
    }

    @Test
    @DisplayName("a login header in a template is refused like in the benchmark")
    void loginHeader() {
        ExampleResponse example = example("standard-seed");

        PreviewResponse preview = service.preview(
                example.configuration().replace("Idempotency-Key", "X-Login"),
                example.seedResponse().replace("\"Authorization\": \"Bearer example-token-1001\"", "\"x-login\": \"t\""));

        assertThat(preview.operations().get("deposit").problem()).contains("login header");
    }

    @Test
    @DisplayName("without a usable sample, seed, audit and cleanup are still shown")
    void brokenSample() {
        ExampleResponse example = example("custom-seed");

        assertThat(service.preview(example.configuration(), "{").normalized().problem()).contains("not valid JSON");
        assertThat(service.preview(example.configuration(), " ").operations().get("reserve").problem())
                .contains("no example answer of your Seed API yet");
        PreviewResponse preview = service.preview(
                example.configuration(), example.seedResponse().replace("car_id", "vehicle"));

        assertThat(preview.normalized().problem()).contains("users/data/vehicleId").contains("/car_id");
        assertThat(preview.operations().get("reserve").problem()).isEqualTo(preview.normalized().problem());
        assertThat(preview.operations().get("reserve").variables()).isNotEmpty();
        assertThat(preview.management().get("seed").problem()).isNull();
    }

    /** Removes or replaces one part of the custom API example. */
    private PreviewResponse previewWithout(String pointer, String replacement) {
        ExampleResponse example = example("custom-api");
        JsonNode configuration = json(example.configuration());
        int slash = pointer.lastIndexOf('/');
        ObjectNode parent = (ObjectNode) configuration.at(pointer.substring(0, slash));
        if (replacement == null) {
            parent.remove(pointer.substring(slash + 1));
        } else {
            parent.set(pointer.substring(slash + 1), json(replacement));
        }
        return service.preview(configuration.toString(), example.seedResponse());
    }

    /** The last column names the previews that cannot be built. All others must stay. */
    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', nullValues = "missing", textBlock = """
            /operations/deposit                | missing     | deposit
            /operations/deposit/path           | missing     | deposit
            /operations/deposit/path           | "no-slash"  | deposit
            /operations/deposit/outcomes       | missing     |
            /operations/deposit/outcomes       | []          |
            /operations/spaces/board           | missing     |
            /operations                        | missing     | reserve deposit spaces
            /seed/response/users/userId        | missing     | reserve deposit spaces
            /seed/request/body                 | missing     | seed
            /money/unit                        | missing     | seed reserve deposit spaces
            /application/baseUrl               | missing     | seed audit cleanup reserve deposit spaces
            /managementAuth                    | missing     | seed audit cleanup
            /managementPaths/audit             | "no-slash"  | seed audit cleanup
            """)
    @DisplayName("an unfinished part takes away only the previews that depend on it")
    void unfinishedPart(String pointer, String replacement, String lost) {
        PreviewResponse preview = previewWithout(pointer, replacement);

        Map<String, PreviewResponse.Request> all = new HashMap<>(preview.management());
        all.putAll(preview.operations());
        Set<String> expected = lost == null ? Set.of() : Set.of(lost.split(" "));
        assertThat(preview.issues()).anyMatch(ValidationIssue::isError);
        assertThat(all).hasSize(6).allSatisfy((name, request) -> {
            if (expected.contains(name)) {
                assertThat(request.problem()).isNotBlank();
                assertThat(request.url()).isNull();
            } else {
                assertThat(request.problem()).isNull();
                assertThat(request.url()).startsWith("http://mock-custom");
            }
        });
    }

    @Test
    @DisplayName("an unfinished own seed format is never replaced by the standard format")
    void unfinishedSeedFormat() {
        ExampleResponse standard = example("standard-seed");
        ObjectNode configuration = (ObjectNode) json(standard.configuration());
        configuration.set("seed", json("{\"request\":{},\"response\":{}}"));

        PreviewResponse preview = service.preview(configuration.toString(), standard.seedResponse());

        assertThat(preview.management().get("seed").body()).isNull();
        assertThat(preview.management().get("seed").variables()).extracting(PreviewResponse.Variable::sample)
                .doesNotContainNull();
        assertThat(preview.normalized().problem()).contains("not connected completely");
        assertThat(preview.normalized().user()).isNull();
    }

    @Test
    @DisplayName("an empty configuration and broken text have findings and no previews")
    void nothingYet() {
        for (String text : List.of("{}", "{", "[]", "{\"operations\":5}")) {
            PreviewResponse preview = service.preview(text, "{}");

            assertThat(preview.issues()).isNotEmpty();
            assertThat(preview.wellFormed()).isFalse();
            assertThat(preview.management().values()).allMatch(request -> request.url() == null);
            assertThat(preview.operations().values()).allMatch(request -> request.url() == null);
        }
    }
}
