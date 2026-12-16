package com.kronos.benchmark.core.builder;

import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.seed.SeedPageRequest;
import com.kronos.benchmark.core.money.MoneyConverter;
import com.kronos.benchmark.core.resolver.TemplateResolver;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/** Writes a seed request in the participant's format. The standard format is just the default template. */
public final class SeedRequestBuilder {

    private static final JsonNode STANDARD_BODY = JsonMappers.standard().readTree("""
            {
              "runId": "{{batch.runId}}",
              "batchId": "{{batch.id}}",
              "offset": "{{seed.offset}}",
              "count": "{{seed.count}}",
              "totalUsers": "{{seed.totalUsers}}",
              "initialBalance": "{{seed.initialBalance}}",
              "currency": "{{money.currency}}",
              "requiredSpaces": "{{seed.requiredSpaces}}",
              "credentialsValidUntil": "{{seed.credentialsValidUntil}}"
            }""");

    private final ParticipantConfiguration configuration;
    private final MoneyConverter money;

    public SeedRequestBuilder(ParticipantConfiguration configuration) {
        this.configuration = configuration;
        this.money = new MoneyConverter(configuration.money());
    }

    public JsonNode build(SeedPageRequest request) {
        boolean custom = configuration.seed() != null && configuration.seed().request() != null;
        return TemplateResolver.resolve(
                custom ? configuration.seed().request().body() : STANDARD_BODY, variables(request));
    }

    /** The value that {@code {{name}}} stands for in this request. */
    public JsonNode value(SeedPageRequest request, String name) {
        return TemplateResolver.resolve(JsonNodeFactory.instance.stringNode("{{" + name + "}}"), variables(request));
    }

    private JsonNode variables(SeedPageRequest request) {
        ObjectNode root = JsonNodeFactory.instance.objectNode();
        root.putObject("batch").put("id", request.batchId()).put("runId", request.runId());
        root.putObject("money").put("currency", configuration.money().currency());
        root.putObject("seed")
                .put("offset", request.offset())
                .put("count", request.count())
                .put("totalUsers", request.totalUsers())
                .put("requiredSpaces", request.requiredSpaces())
                .put("initialBalance", money.fromMinor(request.initialBalanceMinor()))
                .put("initialBalanceMinor", request.initialBalanceMinor())
                .put("credentialsValidUntil", request.credentialsValidUntil().toString());
        return root;
    }
}
