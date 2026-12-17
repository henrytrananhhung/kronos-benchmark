package com.kronos.benchmark.worker.client;

import com.kronos.benchmark.core.builder.ManagementRequests;
import com.kronos.benchmark.core.builder.SeedRequestBuilder;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.mapper.SeedResponseMapper;
import com.kronos.benchmark.core.model.configuration.ManagementAuth;
import com.kronos.benchmark.core.model.configuration.ManagementPaths;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.evidence.AuditSection;
import com.kronos.benchmark.core.model.evidence.AuditStatus;
import com.kronos.benchmark.core.model.evidence.CleanupResponse;
import com.kronos.benchmark.core.model.seed.SeedPage;
import com.kronos.benchmark.core.model.seed.SeedPageRequest;
import com.kronos.benchmark.core.validator.ContractSchema;
import com.kronos.benchmark.core.validator.ValidationIssue;
import com.kronos.benchmark.worker.config.KeySource;
import com.kronos.benchmark.worker.config.ManagementKey;
import com.kronos.benchmark.worker.exception.ParticipantException;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

/** Calls seed, audit and cleanup. Every call may be repeated safely, so short problems are retried. */
public final class ManagementClient {

    private static final Logger LOG = LoggerFactory.getLogger(ManagementClient.class);
    private static final int ATTEMPTS = 3;

    private final ParticipantHttp http;
    private final Map<String, String> headers = new LinkedHashMap<>();
    /** Null when the application needs none. */
    private final ManagementKey key;
    private final ManagementPaths paths;
    private final SeedRequestBuilder seedRequests;
    private final SeedResponseMapper seedResponses;

    public ManagementClient(ParticipantHttp http, ParticipantConfiguration configuration, KeySource keys) {
        this.http = http;
        this.paths = configuration.managementPaths();
        this.seedRequests = new SeedRequestBuilder(configuration);
        this.seedResponses = new SeedResponseMapper(configuration);
        ManagementAuth auth = configuration.managementAuth();
        this.key = auth.needsKey() ? keys.find(configuration.application()) : null;
        if (key != null) {
            headers.putAll(auth.headers(key.value()));
        }
        headers.put("X-Kronos-Contract-Version", "1");
    }

    public SeedPage seed(SeedPageRequest request) {
        return seedResponses.map(post(paths.seed(), seedRequests.build(request)), request.batchId());
    }

    /**
     * An audit status with the time of the one call that brought it. Refused calls before it are not included, because
     * the server's clock is read during the successful one.
     *
     * @param sentAt    on our clock
     * @param roundTrip elapsed time, independent of any clock
     */
    public record TimedStatus(AuditStatus status, Instant sentAt, Duration roundTrip) {
    }

    /** What the last successful call returned. */
    private record Answer(JsonNode body, Instant sentAt, Duration roundTrip) {
    }

    public AuditStatus auditStatus(String runId, String batchId) {
        return timedAuditStatus(runId, batchId).status();
    }

    public TimedStatus timedAuditStatus(String runId, String batchId) {
        Answer answer = call(paths.audit(), ManagementRequests.audit(runId, batchId, "status", null));
        check("audit", ContractSchema.AUDIT_STATUS, answer.body(), batchId);
        return new TimedStatus(convert(answer.body(), AuditStatus.class), answer.sentAt(), answer.roundTrip());
    }

    /** Reads all pages of one section. */
    public <T> List<T> auditSection(String runId, String batchId, AuditSection section, Class<T> type) {
        List<T> all = new ArrayList<>();
        Set<String> cursors = new HashSet<>();
        String cursor = null;
        do {
            JsonNode page = post(paths.audit(), ManagementRequests.audit(runId, batchId, section.key(), cursor));
            check("audit", ContractSchema.AUDIT_PAGE, page, batchId);
            if (!page.path("section").asString().equals(section.key())) {
                throw new ParticipantException("The audit answered with another section than " + section.key());
            }
            page.path("items").forEach(item -> all.add(convert(item, type)));
            cursor = page.path("nextCursor").isNull() ? null : page.path("nextCursor").asString();
            if (cursor != null && !cursors.add(cursor)) {
                throw new ParticipantException("The audit repeats a cursor in section " + section.key());
            }
        } while (cursor != null);
        return all;
    }

    public CleanupResponse cleanUp(String runId, String batchId) {
        JsonNode answer = post(paths.cleanup(), ManagementRequests.cleanup(runId, batchId));
        check("cleanup", ContractSchema.CLEANUP_RESPONSE, answer, batchId);
        return convert(answer, CleanupResponse.class);
    }

    private static void check(String name, ContractSchema schema, JsonNode answer, String batchId) {
        List<ValidationIssue> issues = schema.validate(answer);
        if (!issues.isEmpty()) {
            throw new ParticipantException("The " + name + " answer breaks the contract at "
                    + issues.getFirst().location() + ": " + issues.getFirst().message());
        }
        if (!answer.path("batchId").asString().equals(batchId)) {
            throw new ParticipantException("The " + name + " answer belongs to another batch");
        }
    }

    private static <T> T convert(JsonNode node, Class<T> type) {
        try {
            return JsonMappers.standard().treeToValue(node, type);
        } catch (JacksonException e) {
            throw new ParticipantException("An answer has a value of the wrong kind: " + e.getOriginalMessage());
        }
    }

    private JsonNode post(String path, JsonNode request) {
        return call(path, request).body();
    }

    private Answer call(String path, JsonNode request) {
        String body = JsonMappers.standard().writeValueAsString(request);
        String problem = "";
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            if (attempt > 1) {
                LOG.warn("{} - trying again ({} of {})", problem, attempt, ATTEMPTS);
                waitBefore(attempt);
            }
            try {
                Instant sentAt = Instant.now();
                long start = System.nanoTime();
                HttpResponse<String> response = http.send("POST", path, headers, body);
                Duration roundTrip = Duration.ofNanos(System.nanoTime() - start);
                int status = response.statusCode();
                if (status == 200) {
                    return new Answer(parse(path, response.body()), sentAt, roundTrip);
                }
                problem = describe(path, response);
                if (status != 429 && status < 500) {
                    throw new ParticipantException(problem);
                }
            } catch (HttpTimeoutException e) {
                problem = path + " did not answer in time";
            } catch (IOException e) {
                problem = path + " cannot be reached (" + e.getClass().getSimpleName() + ")";
            }
        }
        throw new ParticipantException(problem);
    }

    private static JsonNode parse(String path, String body) {
        try {
            return JsonMappers.standard().readTree(body);
        } catch (JacksonException e) {
            // The original message could quote login data.
            throw new ParticipantException(path + " answered with invalid JSON");
        }
    }

    /** Uses only the documented error fields, and removes the key in case the application repeats it. */
    private String describe(String path, HttpResponse<String> response) {
        int status = response.statusCode();
        if (status == 401 || status == 403) {
            return key != null ? path + " refused the management key (HTTP " + status + ")"
                    : path + " wants a login (HTTP " + status + "), but the configuration says that Seed, Audit and "
                            + "Cleanup need no management key. Choose how the key is sent in the step Connection";
        }
        String detail = "";
        try {
            JsonNode error = JsonMappers.standard().readTree(response.body());
            detail = (error.path("code").asString("") + " " + error.path("message").asString("")).strip();
            if (key != null) {
                detail = detail.replace(key.value(), "***");
            }
        } catch (JacksonException e) {
            // The status alone has to do.
        }
        String text = path + " answered with HTTP " + status + (detail.isEmpty() ? "" : ": " + detail);
        return text.length() > 300 ? text.substring(0, 300) : text;
    }

    private static void waitBefore(int attempt) {
        try {
            Thread.sleep(1_000L * (attempt - 1));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ParticipantException("Interrupted while waiting for the application");
        }
    }
}
