package com.kronos.benchmark.core.builder;

import com.kronos.benchmark.core.exception.TemplateException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.Operation;
import com.kronos.benchmark.core.model.operation.PreparedRequest;
import com.kronos.benchmark.core.resolver.TemplateResolver;
import com.kronos.benchmark.core.validator.HeaderRules;
import com.kronos.benchmark.core.model.seed.SeededUser;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeSet;
import tools.jackson.databind.JsonNode;

/** Builds the business requests of one operation. Used for the benchmark and for previews, so both always agree. */
public final class BusinessRequestBuilder {

    private final Operation operation;

    public BusinessRequestBuilder(Operation operation) {
        this.operation = operation;
    }

    /**
     * Refuses templates that set a login header. With the standard seed format, the names of these headers are known
     * only after seeding.
     */
    public void refuseLoginHeaders(Collection<SeededUser> users) {
        Set<String> login = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        users.forEach(user -> login.addAll(user.headers().keySet()));
        for (String name : operation.headers().keySet()) {
            if (login.contains(name)) {
                throw new TemplateException("The header " + name
                        + " is also a login header from the seed answer. Remove it from the configuration");
            }
        }
    }

    public PreparedRequest build(VariableContext context) {
        JsonNode variables = context.variables();
        return new PreparedRequest(operation.method(), path(variables), headers(variables), body(variables));
    }

    private String path(JsonNode variables) {
        String path = TemplateResolver.resolveUrlPart(operation.path(), variables);
        if (operation.query().isEmpty()) {
            return path;
        }
        StringJoiner query = new StringJoiner("&", path + "?", "");
        operation.query().forEach((name, value) -> query.add(TemplateResolver.encode(name) + "="
                + TemplateResolver.encode(TemplateResolver.resolveText(value.asString(), variables))));
        return query.toString();
    }

    private Map<String, String> headers(JsonNode variables) {
        Map<String, String> headers = new LinkedHashMap<>();
        operation.headers().forEach((name, template) -> {
            String value = TemplateResolver.resolveText(template, variables);
            if (!HeaderRules.isValidValue(value)) {
                throw new TemplateException(
                        "The value of header " + name + " is empty or has characters that are not allowed");
            }
            headers.put(name, value);
        });
        return headers;
    }

    private String body(JsonNode variables) {
        return operation.body() == null
                ? null
                : JsonMappers.standard().writeValueAsString(TemplateResolver.resolve(operation.body(), variables));
    }
}
