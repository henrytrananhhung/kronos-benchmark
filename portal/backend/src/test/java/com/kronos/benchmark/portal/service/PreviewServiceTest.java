package com.kronos.benchmark.portal.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.portal.dto.response.ExampleResponse;
import com.kronos.benchmark.portal.dto.response.PreviewResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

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
    @DisplayName("a login header in a template is refused like in the benchmark")
    void loginHeader() {
        ExampleResponse example = example("standard-seed");

        PreviewResponse preview = service.preview(
                example.configuration().replace("Idempotency-Key", "X-Login"),
                example.seedResponse().replace("\"Authorization\": \"Bearer example-token\"", "\"x-login\": \"t\""));

        assertThat(preview.operations().get("deposit").problem()).contains("login header");
    }

    @Test
    @DisplayName("without a usable sample, seed, audit and cleanup are still shown")
    void brokenSample() {
        ExampleResponse example = example("custom-seed");

        assertThat(service.preview(example.configuration(), "{").normalized().problem()).contains("not valid JSON");
        assertThat(service.preview(example.configuration(), " ").operations().get("reserve").problem())
                .contains("no sample seed answer yet");
        PreviewResponse preview = service.preview(
                example.configuration(), example.seedResponse().replace("car_id", "vehicle"));

        assertThat(preview.normalized().problem()).contains("users/data/vehicleId").contains("/car_id");
        assertThat(preview.operations().get("reserve").problem()).isEqualTo(preview.normalized().problem());
        assertThat(preview.operations().get("reserve").variables()).isNotEmpty();
        assertThat(preview.management().get("seed").problem()).isNull();
    }

    @Test
    @DisplayName("a configuration with a wrong structure has only findings")
    void wrongStructure() {
        PreviewResponse preview = service.preview("{}", "{}");

        assertThat(preview.issues()).isNotEmpty();
        assertThat(preview.management()).isEmpty();
    }
}
