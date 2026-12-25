package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

/**
 * Reads from Google with the identity of this computer. The token stays in the memory of this object: it is never
 * written, logged or put into a message. Redirects are not followed, so it cannot reach another host. For one thread at
 * a time.
 */
public final class GoogleClient {

    private static final int TRIES = 3;
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration ANSWER_TIMEOUT = Duration.ofSeconds(30);
    /** This long before its end, a token is replaced. */
    private static final Duration SAFETY = Duration.ofMinutes(2);

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NEVER).connectTimeout(CONNECT_TIMEOUT).build();
    private final GoogleAddresses addresses;
    private final Duration backoff;
    private String token;
    private Instant tokenEnds = Instant.EPOCH;

    /** @param backoff the pause before the second try. It doubles before the third */
    public GoogleClient(GoogleAddresses addresses, Duration backoff) {
        this.addresses = addresses;
        this.backoff = backoff;
    }

    public GoogleAddresses addresses() {
        return addresses;
    }

    /** @param path beginning with a slash, made of checked names only */
    public JsonNode get(String host, String path, Map<String, String> query) {
        String parameters = query.entrySet().stream()
                .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue())).collect(Collectors.joining("&"));
        return json(send(host + path + (parameters.isEmpty() ? "" : "?" + parameters),
                "Authorization", "Bearer " + token()));
    }

    /**
     * The answer to a call whose refusals the caller handles itself, such as a change of a policy.
     *
     * @param body Google's answer, also for a refusal; an empty object when it was no JSON
     */
    public record Answer(int status, JsonNode body) {

        public boolean ok() {
            return status == 200;
        }

        /** Google's own words for a refusal, shortened, for administrators only: they may name accounts. */
        public String message() {
            String text = body.path("error").path("message").asString("");
            String shown = text.isBlank() ? "HTTP " + status : text;
            return shown.length() > 300 ? shown.substring(0, 300) + " …" : shown;
        }
    }

    /**
     * Posts JSON. Overload and errors of Google are tried again like a GET; any other answer goes back to the caller.
     *
     * @param path beginning with a slash, made of checked names only
     */
    public Answer post(String host, String path, JsonNode body) {
        return post(host, path, request -> request.header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JsonMappers.standard().writeValueAsString(body))));
    }

    /**
     * Posts without a body, for a call that only names what is to happen.
     *
     * @param reason for the audit log of Google, such as who asked
     */
    public Answer post(String host, String path, String reason) {
        return post(host, path, request -> request.header("X-Goog-Request-Reason", reason)
                .POST(HttpRequest.BodyPublishers.noBody()));
    }

    private Answer post(String host, String path, UnaryOperator<HttpRequest.Builder> content) {
        HttpRequest request = content.apply(HttpRequest.newBuilder(URI.create(host + path)).timeout(ANSWER_TIMEOUT)
                .header("Authorization", "Bearer " + token()).header("Accept", "application/json")).build();
        HttpResponse<String> answer = exchange(request, false);
        JsonNode parsed;
        try {
            parsed = JsonMappers.standard().readTree(answer.body());
        } catch (JacksonException e) {
            parsed = JsonMappers.standard().createObjectNode();
        }
        return new Answer(answer.statusCode(), parsed == null ? JsonMappers.standard().createObjectNode() : parsed);
    }

    /** What this computer knows about itself, for example {@code instance/id}. */
    String metadata(String path) {
        return send(addresses.metadata() + "/computeMetadata/v1/" + path, "Metadata-Flavor", "Google").trim();
    }

    private String token() {
        if (tokenEnds.isBefore(Instant.now().plus(SAFETY))) {
            JsonNode answer = json(metadata("instance/service-accounts/default/token"));
            token = answer.path("access_token").asString("");
            tokenEnds = Instant.now().plusSeconds(answer.path("expires_in").asInt(0));
        }
        return token;
    }

    private String send(String address, String header, String value) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(address)).timeout(ANSWER_TIMEOUT)
                .header(header, value).header("Accept", "application/json").build();
        return exchange(request, true).body();
    }

    /** @param strict whether anything but 200 is an exception; otherwise only failures to get any answer are */
    private HttpResponse<String> exchange(HttpRequest request, boolean strict) {
        Duration pause = backoff;
        for (int tried = 1; ; tried++) {
            try {
                HttpResponse<String> answer = http.send(request, HttpResponse.BodyHandlers.ofString());
                int status = answer.statusCode();
                if (status == 200) {
                    return answer;
                }
                if (status != 429 && status < 500 || tried == TRIES) {
                    if (!strict) {
                        return answer;
                    }
                    throw new GoogleException(reason(status, answer.body()));
                }
                Thread.sleep(pause);
            } catch (IOException e) {
                if (tried == TRIES) {
                    throw new GoogleException(MissingReason.ERROR);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new GoogleException(MissingReason.ERROR);
            }
            pause = pause.multipliedBy(2);
        }
    }

    private static MissingReason reason(int status, String body) {
        return switch (status) {
            case 403 -> body.contains("SERVICE_DISABLED") ? MissingReason.API_DISABLED : MissingReason.NO_PERMISSION;
            case 404 -> MissingReason.NOT_FOUND;
            default -> MissingReason.ERROR;
        };
    }

    private static JsonNode json(String body) {
        try {
            return JsonMappers.standard().readTree(body);
        } catch (JacksonException e) {
            throw new GoogleException(MissingReason.ERROR);
        }
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }
}
