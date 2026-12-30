package com.kronos.benchmark.portal.service.integration;

import com.kronos.benchmark.core.builder.BusinessRequestBuilder;
import com.kronos.benchmark.core.builder.ManagementRequests;
import com.kronos.benchmark.core.builder.RequestUrl;
import com.kronos.benchmark.core.builder.SeedRequestBuilder;
import com.kronos.benchmark.core.builder.VariableContext;
import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.mapper.CheckedConfiguration;
import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.mapper.SeedResponseMapper;
import com.kronos.benchmark.core.model.configuration.ManagementAuth;
import com.kronos.benchmark.core.model.configuration.ManagementPaths;
import com.kronos.benchmark.core.model.configuration.Operation;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.OperationInput;
import com.kronos.benchmark.core.model.operation.PreparedRequest;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.seed.SeedPage;
import com.kronos.benchmark.core.model.seed.SeedPageRequest;
import com.kronos.benchmark.core.model.seed.SeededSpace;
import com.kronos.benchmark.core.model.seed.SeededUser;
import com.kronos.benchmark.core.resolver.KnownVariables;
import com.kronos.benchmark.core.validator.FinishedParts;
import com.kronos.benchmark.portal.dto.integration.PreviewResponse;
import com.kronos.benchmark.portal.dto.integration.PreviewResponse.Normalized;
import com.kronos.benchmark.portal.dto.integration.PreviewResponse.Request;
import com.kronos.benchmark.portal.dto.integration.PreviewResponse.Variable;
import com.kronos.benchmark.portal.service.ApplicationService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Shows the requests that a benchmark would send, built by the same code as in the worker. Nothing is sent. The
 * values come from a sample seed answer and from the fixed samples below.
 */
@Service
public class PreviewService {

    private static final String HIDDEN = "[REDACTED]";
    static final String RUN_ID = "20261216-101500-a1b2c3";
    static final String BATCH_ID = RUN_ID + "-trial";
    private static final UUID OPERATION_ID = UUID.fromString("0b9f8a52-6c1e-4d8f-9f43-2a7d5e1c0b11");

    private final ConfigurationReader reader = new ConfigurationReader();

    public PreviewResponse preview(String configurationText, String sampleText) {
        CheckedConfiguration checked = reader.check(configurationText);
        FinishedParts parts = checked.parts();
        Sample sample = sample(parts, sampleText);
        Map<String, Request> operations = new LinkedHashMap<>();
        for (BenchmarkOperation type : ParkingBenchmark.OPERATIONS.all()) {
            operations.put(type.id(), business(parts, type, sample));
        }
        return new PreviewResponse(checked.issues(), management(parts), normalized(sample), operations,
                checked.wellFormed(), ApplicationService.saveRefusals(checked).isEmpty());
    }

    /** What a participant has to finish first, for each part that a preview can depend on. */
    private static final Map<String, String> FIRST = Map.of(
            "/application", "Enter the name and the address of your application first",
            "/managementAuth", "Say first how Seed, Audit and Cleanup are protected",
            "/managementPaths", "Correct the paths of Seed, Audit and Cleanup first",
            "/money", "Say first how your Seed API writes amounts",
            "/seed/request", "The request of your Seed API is not described completely yet",
            "/seed/response", "The answer of your Seed API is not connected completely yet");

    /** The first reason why these parts do not allow a preview, or null. */
    private static String blocker(FinishedParts parts, String... needed) {
        return Stream.of(needed).filter(parts::isUnfinished).map(FIRST::get).findFirst().orElse(null);
    }

    /** The mapped sample answer, or the reason why it cannot be mapped. */
    private record Sample(String batchId, SeedPage page, String problem) {

        SeededUser user() {
            return page.users().getFirst();
        }
    }

    private static Sample sample(FinishedParts parts, String text) {
        String blocker = blocker(parts, "/seed/response", "/money");
        if (blocker != null) {
            return new Sample(BATCH_ID, null, blocker);
        }
        if (text.isBlank()) {
            return new Sample(BATCH_ID, null, "There is no example answer of your Seed API yet. Add one under Test data");
        }
        ParticipantConfiguration configuration = parts.configuration();
        try {
            JsonNode answer = JsonMappers.standard().readTree(text);
            // In the standard format, the answer names its batch. A sample may come from any batch.
            boolean custom = configuration.seed() != null && configuration.seed().response() != null;
            String batchId = custom ? BATCH_ID : answer.path("batchId").asString(BATCH_ID);
            SeedPage page = new SeedResponseMapper(configuration).map(answer, batchId);
            return page.users().isEmpty() || page.spaces().isEmpty()
                    ? new Sample(BATCH_ID, null, "The example answer of your Seed API needs at least one user and one space")
                    : new Sample(batchId, page, null);
        } catch (JacksonException e) {
            return new Sample(BATCH_ID, null, "The example answer of your Seed API is not valid JSON");
        } catch (KronosException e) {
            return new Sample(BATCH_ID, null, e.getMessage());
        }
    }

    private static Map<String, Request> management(FinishedParts parts) {
        ParticipantConfiguration configuration = parts.configuration();
        ManagementPaths paths = configuration.managementPaths();
        String blocker = blocker(parts, "/application", "/managementAuth", "/managementPaths");
        Map<String, Request> requests = new LinkedHashMap<>();
        requests.put("seed", seed(parts));
        requests.put("audit", blocker != null ? nothing(blocker) : fixed(configuration, paths.audit(),
                ManagementRequests.audit(RUN_ID, BATCH_ID, "status", null)));
        requests.put("cleanup", blocker != null ? nothing(blocker)
                : fixed(configuration, paths.cleanup(), ManagementRequests.cleanup(RUN_ID, BATCH_ID)));
        return requests;
    }

    private static Request nothing(String problem) {
        return new Request("POST", null, Map.of(), null, List.of(), problem);
    }

    private static Request seed(FinishedParts parts) {
        ParticipantConfiguration configuration = parts.configuration();
        if (parts.isUnfinished("/money")) {
            return new Request("POST", null, Map.of(), null,
                    variables(KnownVariables.ofSeedRequest(), name -> null), FIRST.get("/money"));
        }
        // The sample request is the one of a trial.
        long balance =
                ParkingBenchmark.OPENING_BALANCE.movePointRight(configuration.money().decimals()).longValueExact();
        SeedPageRequest page = new SeedPageRequest(RUN_ID, BATCH_ID, 0, ParkingBenchmark.TRIAL_USERS,
                ParkingBenchmark.TRIAL_USERS, balance, ParkingBenchmark.SPACES, Instant.parse("2026-12-16T11:15:00Z"));
        SeedRequestBuilder builder = new SeedRequestBuilder(configuration);
        List<Variable> variables =
                variables(KnownVariables.ofSeedRequest(), name -> builder.value(page, name));
        String blocker = blocker(parts, "/application", "/managementAuth", "/managementPaths", "/seed/request");
        if (blocker != null) {
            return new Request("POST", null, Map.of(), null, variables, blocker);
        }
        String url = RequestUrl.of(configuration.application().baseUrl(), configuration.managementPaths().seed());
        try {
            return new Request("POST", url, managementHeaders(configuration), pretty(builder.build(page)), variables,
                    null);
        } catch (KronosException e) {
            return new Request("POST", url, Map.of(), null, variables, e.getMessage());
        }
    }

    private static Request fixed(ParticipantConfiguration configuration, String path, JsonNode body) {
        return new Request("POST", RequestUrl.of(configuration.application().baseUrl(), path),
                managementHeaders(configuration), pretty(body), List.of(), null);
    }

    private static Map<String, String> managementHeaders(ParticipantConfiguration configuration) {
        ManagementAuth auth = configuration.managementAuth();
        Map<String, String> headers = new LinkedHashMap<>();
        headers.putAll(auth.headers(HIDDEN));
        headers.put("X-Kronos-Contract-Version", "1");
        headers.put("Content-Type", "application/json");
        headers.put("Accept", "application/json");
        return headers;
    }

    private static Request business(FinishedParts parts, BenchmarkOperation type, Sample sample) {
        ParticipantConfiguration configuration = parts.configuration();
        Operation operation = configuration.operations().get(type);
        String method = operation == null ? null : operation.method();
        if (sample.page() == null) {
            return new Request(method, null, Map.of(), null,
                    variables(KnownVariables.of(type), name -> null), sample.problem());
        }
        VariableContext context = context(configuration, type, sample);
        List<Variable> variables = variables(names(type, sample), context::value);
        String blocker = operation == null ? "This API is not described yet" : blocker(parts, "/application");
        if (blocker != null) {
            return new Request(method, null, Map.of(), null, variables, blocker);
        }
        try {
            BusinessRequestBuilder builder = new BusinessRequestBuilder(operation);
            builder.refuseLoginHeaders(sample.page().users());
            PreparedRequest request = builder.build(context);
            Map<String, String> headers = new LinkedHashMap<>(request.headers());
            sample.user().headers().forEach((name, value) -> headers.put(name, hide(value)));
            if (request.body() != null) {
                headers.put("Content-Type", "application/json");
            }
            return new Request(request.method(),
                    RequestUrl.of(configuration.application().baseUrl(), request.path()), headers,
                    request.body() == null ? null : pretty(JsonMappers.standard().readTree(request.body())),
                    variables, null);
        } catch (KronosException e) {
            return new Request(operation.method(), null, Map.of(), null, variables, e.getMessage());
        }
    }

    private static VariableContext context(
            ParticipantConfiguration configuration, BenchmarkOperation type, Sample sample) {
        VariableContext context =
                new VariableContext(RUN_ID, sample.batchId(), sample.page().booking(), configuration.money())
                        .user(sample.user()).operation(OPERATION_ID);
        if (type.uses(OperationInput.SPACE)) {
            context.space(sample.page().spaces().getFirst());
        }
        if (type.uses(OperationInput.AMOUNT)) {
            // Like the benchmark, which deposits a multiple of the price.
            context.deposit(2 * sample.page().booking().priceMinor());
        }
        return context;
    }

    private static List<String> names(BenchmarkOperation type, Sample sample) {
        List<String> names = new ArrayList<>();
        sample.user().data().propertyNames().forEach(name -> names.add(KnownVariables.USER_DATA + name));
        if (type.uses(OperationInput.SPACE)) {
            sample.page().spaces().getFirst().data().propertyNames()
                    .forEach(name -> names.add(KnownVariables.SPACE_DATA + name));
        }
        names.addAll(KnownVariables.of(type));
        return names;
    }

    private static List<Variable> variables(List<String> names, Function<String, JsonNode> values) {
        return names.stream().map(name -> {
            JsonNode value;
            try {
                value = values.apply(name);
            } catch (KronosException e) {
                // A field with an unusual name cannot be used in a template.
                value = null;
            }
            return new Variable(name, value == null ? null : JsonMappers.standard().writeValueAsString(value));
        }).toList();
    }

    private static Normalized normalized(Sample sample) {
        if (sample.page() == null) {
            return new Normalized(null, null, null, sample.problem());
        }
        ObjectNode user = JsonNodeFactory.instance.objectNode().put("userId", sample.user().userId());
        ObjectNode headers = user.putObject("headers");
        sample.user().headers().forEach((name, value) -> headers.put(name, hide(value)));
        user.set("data", sample.user().data());
        user.put("initialBalanceMinor", sample.user().initialBalanceMinor());
        SeededSpace first = sample.page().spaces().getFirst();
        ObjectNode space = JsonNodeFactory.instance.objectNode();
        space.set("spaceId", first.spaceId());
        space.put("number", first.number()).set("data", first.data());
        ObjectNode booking = JsonNodeFactory.instance.objectNode()
                .put("open", sample.page().booking().open())
                .put("date", sample.page().booking().date().toString())
                .put("priceMinor", sample.page().booking().priceMinor());
        if (sample.page().credentialsExpireAt() != null) {
            booking.put("credentialsExpireAt", sample.page().credentialsExpireAt().toString());
        }
        return new Normalized(pretty(user), pretty(space), pretty(booking), null);
    }

    /** Keeps only the kind of login, such as "Bearer", because a missing one is a common mistake. */
    private static String hide(String value) {
        return value.matches("(?i)(Bearer|Basic|Token) .+") ? value.substring(0, value.indexOf(' ') + 1) + HIDDEN : HIDDEN;
    }

    static String pretty(JsonNode node) {
        return JsonMappers.standard().writerWithDefaultPrettyPrinter().writeValueAsString(node);
    }
}
