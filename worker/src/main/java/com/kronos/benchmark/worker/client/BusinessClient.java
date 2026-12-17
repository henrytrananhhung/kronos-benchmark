package com.kronos.benchmark.worker.client;

import com.kronos.benchmark.core.builder.BusinessRequestBuilder;
import com.kronos.benchmark.core.builder.VariableContext;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.Operation;
import com.kronos.benchmark.core.model.configuration.OutcomeRule;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.PreparedRequest;
import com.kronos.benchmark.core.resolver.JsonFields;
import java.io.IOException;
import java.net.http.HttpHeaders;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

/** Sends single business requests outside the measured load, and reads the answer with the rules of the configuration. */
public final class BusinessClient {

    private final ParticipantHttp http;
    private final ParticipantConfiguration configuration;

    public BusinessClient(ParticipantHttp http, ParticipantConfiguration configuration) {
        this.http = http;
        this.configuration = configuration;
    }

    /** @param status 0 when there was no answer */
    public record Answer(int status, Outcome outcome) {
    }

    /** @param login the only headers that say who sends the request. They may be wrong or missing on purpose */
    public Answer send(BenchmarkOperation type, VariableContext context, Map<String, String> login) {
        Operation operation = configuration.operations().get(type);
        PreparedRequest request = new BusinessRequestBuilder(operation).build(context);
        Map<String, String> headers = new LinkedHashMap<>(request.headers());
        headers.putAll(login);
        try {
            HttpResponse<String> response = http.send(request.method(), request.path(), headers, request.body());
            return new Answer(response.statusCode(), outcome(operation.outcomes(), response));
        } catch (IOException e) {
            return new Answer(0, Outcome.UNKNOWN);
        }
    }

    /** The first matching rule decides, as in classify.js. Without one, the meaning of the answer is not known. */
    private static Outcome outcome(List<OutcomeRule> rules, HttpResponse<String> response) {
        JsonNode body = parse(response.body());
        return rules.stream()
                .filter(rule -> rule.status().contains(response.statusCode())
                        && (rule.where().isEmpty() || body != null && JsonFields.matchAll(body, rule.where()))
                        && rule.whereHeader().entrySet().stream()
                                .allMatch(condition -> matches(response.headers(), condition)))
                .findFirst().map(OutcomeRule::as).orElse(Outcome.TECHNICAL_ERROR);
    }

    private static boolean matches(HttpHeaders headers, Map.Entry<String, JsonNode> condition) {
        String actual = headers.firstValue(condition.getKey()).orElse(null);
        JsonNode allowed = condition.getValue();
        return actual != null && (allowed.isArray()
                ? allowed.valueStream().anyMatch(value -> value.asString().equals(actual))
                : allowed.asString().equals(actual));
    }

    private static JsonNode parse(String text) {
        try {
            return text == null || text.isBlank() ? null : JsonMappers.standard().readTree(text);
        } catch (JacksonException e) {
            return null;
        }
    }
}
