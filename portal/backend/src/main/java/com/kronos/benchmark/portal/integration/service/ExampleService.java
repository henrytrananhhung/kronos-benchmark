package com.kronos.benchmark.portal.integration.service;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.portal.integration.dto.ExampleResponse;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.stereotype.Service;

/** The published examples, so that nobody has to start with an empty page. */
@Service
public class ExampleService {

    private final List<ExampleResponse> examples = List.of(
            example("standard-seed", "standard"),
            example("custom-seed", "custom"),
            example("custom-api", "custom"),
            example("no-login", "no-login"),
            example("no-authentication", "no-login"));

    public List<ExampleResponse> findAll() {
        return examples;
    }

    private static ExampleResponse example(String id, String seedResponse) {
        String configuration = resource(id);
        String name = JsonMappers.standard().readTree(configuration).at("/application/name").asString();
        return new ExampleResponse(id, name, configuration, resource("seed-responses/" + seedResponse));
    }

    public static String resource(String name) {
        try (InputStream stream = ExampleService.class.getResourceAsStream("/kronos/examples/" + name + ".json")) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
