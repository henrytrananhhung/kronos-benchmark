package com.kronos.benchmark.core.resolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.TemplateException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

class TemplateResolverTest {

    private static final JsonNode VARIABLES = json("""
            {"user": {"userId": "1001", "data": {"vehicleId": 2001, "vip": true, "note": null, "ratio": 0.10,
                                                  "car": {"id": "c-1"}, "tags": ["a", "b"], "tricky": "a/b?c=d&e#f ü"}},
             "space": {"spaceId": 12}}""");

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            "{{user.data.vehicleId}}"          | 2001
            "{{ user.userId }}"                | "1001"
            "{{user.data.vip}}"                | true
            "{{user.data.note}}"               | null
            "{{user.data.car}}"                | {"id":"c-1"}
            "{{user.data.tags}}"               | ["a","b"]
            "car {{user.data.vehicleId}}!"     | "car 2001!"
            "{{space.spaceId}}{{space.spaceId}}" | "1212"
            "plain"                            | "plain"
            7                                  | 7
            """)
    void keepsTheTypeOfWholeValuesAndTurnsEmbeddedValuesIntoText(String template, String expected) {
        assertThat(TemplateResolver.resolve(json(template), VARIABLES)).isEqualTo(json(expected));
    }

    @Test
    void fillsNestedObjectsAndArraysWithoutChangingTheTemplate() {
        JsonNode template = json("""
                {"slot": {"id": "{{space.spaceId}}"}, "cars": ["{{user.data.vehicleId}}", 1], "fixed": false}""");
        String before = template.toString();

        assertThat(TemplateResolver.resolve(template, VARIABLES)).isEqualTo(json("""
                {"slot": {"id": 12}, "cars": [2001, 1], "fixed": false}"""));
        assertThat(template.toString()).isEqualTo(before);
    }

    @Test
    void keepsDecimalsExact() {
        assertThat(TemplateResolver.resolveText("{{user.data.ratio}}", VARIABLES)).isIn("0.1", "0.10");
    }

    @Test
    void reportsTheNameOfAMissingVariable() {
        assertThatThrownBy(() -> TemplateResolver.resolve(json("\"{{user.data.plate}}\""), VARIABLES))
                .isInstanceOf(TemplateException.class)
                .hasMessageContaining("user.data.plate");
    }

    @Test
    void refusesObjectsAndEmptyValuesInsideText() {
        assertThatThrownBy(() -> TemplateResolver.resolveText("x-{{user.data.car}}", VARIABLES))
                .isInstanceOf(TemplateException.class);
        assertThatThrownBy(() -> TemplateResolver.resolveText("x-{{user.data.note}}", VARIABLES))
                .isInstanceOf(TemplateException.class);
    }

    @Test
    void encodesInsertedUrlValuesSoTheyCannotChangeThePath() {
        assertThat(TemplateResolver.resolveUrlPart("/cars/{{user.data.tricky}}/x", VARIABLES))
                .isEqualTo("/cars/a%2Fb%3Fc%3Dd%26e%23f%20%C3%BC/x");
        assertThat(TemplateResolver.encode("..")).isEqualTo("%2E%2E");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{{user.id + 1}}", "{{user.run()}}", "{{}}", "{{user..id}}", "{{user.id", "user.id}}",
        "{{constructor[0]}}", "{{{user.id}}}"})
    void refusesEverythingThatIsNotAVariableName(String template) {
        assertThatThrownBy(() -> TemplateResolver.variablesIn(template)).isInstanceOf(TemplateException.class);
    }

    private static JsonNode json(String text) {
        return JsonMappers.standard().readTree(text);
    }
}
