package com.kronos.benchmark.worker.monitoring;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Stands in for the metadata server and the APIs of Google. Answers only with the right token. */
final class FakeGoogle implements AutoCloseable {

    static final String TOKEN = "ya29.secret-token";
    static final String PROJECT = "parking-project-1";
    private static final Pattern METRIC = Pattern.compile("metric\\.type=\"([^\"]+)\"");

    private final HttpServer server;
    final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    /** Lines of each measurement, by the end of its name. */
    final Map<String, List<String>> series = new HashMap<>();
    /** The answer for each configuration, by the end of its address. */
    final Map<String, String> configurations = new HashMap<>();
    /** Answers that come first, for addresses that contain the key. */
    final Map<String, Deque<Answer>> before = new HashMap<>();
    /** Called with every question, for changes in the middle of a collection. */
    volatile Runnable whenAsked = () -> { };

    record Answer(int status, String body) {
    }

    FakeGoogle() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/", this::handle);
        server.start();
    }

    GoogleAddresses addresses() {
        return GoogleAddresses.from(Map.of(GoogleAddresses.STAND_IN, "http://127.0.0.1:" + server.getAddress().getPort()));
    }

    void answerFirst(String part, int status, String body, int times) {
        for (int i = 0; i < times; i++) {
            before.computeIfAbsent(part, key -> new ArrayDeque<>()).add(new Answer(status, body));
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        String address = URLDecoder.decode(exchange.getRequestURI().toString(), StandardCharsets.UTF_8);
        boolean metadata = address.startsWith("/computeMetadata/");
        Answer answer = metadata
                ? "Google".equals(exchange.getRequestHeaders().getFirst("Metadata-Flavor")) ? metadata(address)
                        : new Answer(403, "")
                : ("Bearer " + TOKEN).equals(exchange.getRequestHeaders().getFirst("Authorization")) ? api(address)
                        : new Answer(401, "{}");
        byte[] body = answer.body().getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(answer.status(), body.length == 0 ? -1 : body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    private static Answer metadata(String address) {
        return address.endsWith("/token") ? new Answer(200, "{\"access_token\":\"" + TOKEN + "\",\"expires_in\":3599}")
                : address.endsWith("instance/id") ? new Answer(200, "123456789\n")
                : address.endsWith("machine-type") ? new Answer(200, "projects/9/machineTypes/n2-standard-8")
                : new Answer(200, "kronos-own-project");
    }

    private Answer api(String address) {
        asked.add(address);
        whenAsked.run();
        for (Map.Entry<String, Deque<Answer>> entry : before.entrySet()) {
            if (address.contains(entry.getKey()) && !entry.getValue().isEmpty()) {
                return entry.getValue().poll();
            }
        }
        if (address.contains("/timeSeries")) {
            Matcher matcher = METRIC.matcher(address);
            String metric = matcher.find() ? matcher.group(1) : "";
            return series.entrySet().stream().filter(entry -> metric.endsWith(entry.getKey())).findFirst()
                    .map(entry -> new Answer(200, "{\"timeSeries\":[" + String.join(",", entry.getValue()) + "]}"))
                    .orElse(new Answer(404, "{\"error\":{\"message\":\"Cannot find metric in " + PROJECT + "\"}}"));
        }
        return configurations.entrySet().stream().filter(entry -> address.endsWith(entry.getKey())).findFirst()
                .map(entry -> new Answer(200, entry.getValue())).orElse(new Answer(404, "{}"));
    }

    /** One line of whole numbers, one per minute from this end on. */
    static String whole(String labels, Instant firstEnd, long... values) {
        return line(labels, firstEnd, Arrays.stream(values).mapToObj(value -> "{\"int64Value\":\"" + value + "\"}").toList());
    }

    static String decimal(String labels, Instant firstEnd, double... values) {
        return line(labels, firstEnd, Arrays.stream(values).mapToObj(value -> "{\"doubleValue\":" + value + "}").toList());
    }

    /** Buckets below 10, 10 to 20, 20 to 40 and above 40. */
    static String buckets(Instant firstEnd, double mean, long... counts) {
        return line("", firstEnd, List.of("{\"distributionValue\":{\"count\":\"" + Arrays.stream(counts).sum()
                + "\",\"mean\":" + mean + ",\"bucketOptions\":{\"explicitBuckets\":{\"bounds\":[10,20,40]}},\"bucketCounts\":["
                + Arrays.stream(counts).mapToObj(count -> "\"" + count + "\"").collect(Collectors.joining(",")) + "]}}"));
    }

    private static String line(String labels, Instant firstEnd, List<String> values) {
        List<String> points = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            Instant end = firstEnd.plusSeconds(60L * i);
            // Google sends the newest first.
            points.addFirst("{\"interval\":{\"startTime\":\"" + end.minusSeconds(60) + "\",\"endTime\":\"" + end
                    + "\"},\"value\":" + values.get(i) + "}");
        }
        return "{\"metric\":{\"labels\":{" + labels + "}},\"resource\":{\"labels\":{\"project_id\":\"" + PROJECT
                + "\"}},\"points\":[" + String.join(",", points) + "]}";
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
