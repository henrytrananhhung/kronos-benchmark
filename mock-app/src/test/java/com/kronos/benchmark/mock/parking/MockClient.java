package com.kronos.benchmark.mock.parking;

import static org.assertj.core.api.Assertions.assertThat;

import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Talks to the running application over HTTP and checks management messages against the published schemas. */
final class MockClient {

    static final String KEY = "test-management-key";
    private static final String SCHEMA = "https://kronos-benchmark.local/schemas/management-api.schema.json";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final SchemaRegistry SCHEMAS = SchemaRegistry.withDefaultDialect(
            SpecificationVersion.DRAFT_2020_12, builder -> builder.schemas(Map.of(SCHEMA, schema())));

    private final HttpClient http = HttpClient.newHttpClient();
    private final String baseUrl;

    MockClient(int port) {
        this.baseUrl = "http://localhost:" + port;
    }

    record Answer(int status, JsonNode body) {

        String code() {
            return body.path("code").asString();
        }
    }

    Answer post(String path, String body, String... headers) {
        return send(request(path, headers).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    Answer put(String path, String body, String... headers) {
        return send(request(path, headers).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(body)));
    }

    Answer get(String path, String... headers) {
        return send(request(path, headers).GET());
    }

    /** Calls a management endpoint with the standard key and checks both messages. */
    JsonNode manage(String path, String body, String requestType, String answerType) {
        assertValid(requestType, JSON.readTree(body));
        Answer answer = post(path, body, "Authorization", "Bearer " + KEY);
        assertThat(answer.status()).as("%s: %s", path, answer.body()).isEqualTo(200);
        assertValid(answerType, answer.body());
        return answer.body();
    }

    JsonNode seed(String batch, int offset, int count, int total) {
        return manage("/api/seed", seedBody(batch, offset, count, total), "SeedRequest", "SeedResponse");
    }

    JsonNode auditStatus(String batch) {
        return manage("/api/audit", auditBody(batch, "status", null, 1000), "AuditRequest", "AuditStatus");
    }

    JsonNode auditPage(String batch, String section, String cursor, int limit) {
        return manage("/api/audit", auditBody(batch, section, cursor, limit), "AuditRequest", "AuditPage");
    }

    JsonNode cleanUp(String batch) {
        return manage("/api/cleanup", "{\"runId\":\"run-1\",\"batchId\":\"" + batch + "\"}",
                "CleanupRequest", "CleanupResponse");
    }

    static String seedBody(String batch, int offset, int count, int total) {
        return """
                {"runId":"run-1","batchId":"%s","offset":%d,"count":%d,"totalUsers":%d,"initialBalance":100,
                 "currency":"USD","requiredSpaces":80,"credentialsValidUntil":"%s"}"""
                .formatted(batch, offset, count, total, inOneHour());
    }

    static Instant inOneHour() {
        return Instant.now().plus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
    }

    static void assertValid(String type, JsonNode message) {
        assertThat(SCHEMAS.getSchema(SchemaLocation.of(SCHEMA + "#/$defs/" + type))
                .validate(message.toString(), InputFormat.JSON)).as(type).isEmpty();
    }

    private static String auditBody(String batch, String section, String cursor, int limit) {
        return "{\"runId\":\"run-1\",\"batchId\":\"%s\",\"section\":\"%s\",\"cursor\":%s,\"limit\":%d}"
                .formatted(batch, section, cursor == null ? "null" : "\"" + cursor + "\"", limit);
    }

    private HttpRequest.Builder request(String path, String... headers) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path));
        return headers.length == 0 ? builder : builder.headers(headers);
    }

    private Answer send(HttpRequest.Builder request) {
        try {
            HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            return new Answer(response.statusCode(), JSON.readTree(response.body()));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static String schema() {
        try (InputStream stream = MockClient.class.getResourceAsStream("/kronos/schemas/management-api.schema.json")) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
