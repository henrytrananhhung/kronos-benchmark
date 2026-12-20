package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.mapper.JsonMappers;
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
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

/**
 * Reads from Google with the identity of this computer. The token stays in the memory of this object: it is never
 * written, logged or put into a message. Redirects are not followed, so it cannot reach another host.
 */
final class GoogleClient {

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
    GoogleClient(GoogleAddresses addresses, Duration backoff) {
        this.addresses = addresses;
        this.backoff = backoff;
    }

    GoogleAddresses addresses() {
        return addresses;
    }

    /** @param path beginning with a slash, made of checked names only */
    JsonNode get(String host, String path, Map<String, String> query) {
        String parameters = query.entrySet().stream()
                .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue())).collect(Collectors.joining("&"));
        return json(send(host + path + (parameters.isEmpty() ? "" : "?" + parameters),
                "Authorization", "Bearer " + token()));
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
        Duration pause = backoff;
        for (int tried = 1; ; tried++) {
            try {
                HttpResponse<String> answer = http.send(request, HttpResponse.BodyHandlers.ofString());
                int status = answer.statusCode();
                if (status == 200) {
                    return answer.body();
                }
                if (status != 429 && status < 500 || tried == TRIES) {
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
