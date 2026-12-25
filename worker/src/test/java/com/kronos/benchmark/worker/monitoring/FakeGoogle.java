package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.json.JsonMappers;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** Stands in for the metadata server and the APIs of Google, also for the launcher. Answers only with the right token. */
public final class FakeGoogle implements AutoCloseable {

    static final String TOKEN = "ya29.secret-token";
    static final String PROJECT = "parking-project-1";
    private static final Pattern METRIC = Pattern.compile("metric\\.type=\"([^\"]+)\"");

    private final HttpServer server;
    public final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    /** Lines of each measurement, by the end of its name. */
    final Map<String, List<String>> series = new HashMap<>();
    /** The answer for each configuration, by the end of its address. */
    final Map<String, String> configurations = new HashMap<>();
    /** Answers that come first, for addresses that contain the key. */
    final Map<String, Deque<Answer>> before = new HashMap<>();
    /** The IAP policy of the portal, as Google keeps it. Its etag changes with every change. */
    volatile ObjectNode policy = (ObjectNode) JsonMappers.standard().readTree(
            "{\"version\":1,\"etag\":\"BwY1\",\"bindings\":[]}");
    /** Accounts that Google does not know: a change that adds one is refused as a whole. */
    final Set<String> unknownAccounts = new HashSet<>();
    /** Bodies of the accepted setIamPolicy calls. */
    final List<JsonNode> written = Collections.synchronizedList(new ArrayList<>());
    private int etags = 1;
    /** Called with every question, for changes in the middle of a collection. */
    volatile Runnable whenAsked = () -> { };
    /** The VM of Kronos. Only a test changes it: after a start, Google still says that it is off. */
    public volatile String machine = "{\"status\":\"TERMINATED\"}";
    /** What the load balancer sees of the portal. */
    public volatile String health = "UNHEALTHY";
    /** The reason given with each accepted start. */
    public final List<String> starts = Collections.synchronizedList(new ArrayList<>());
    /** The public keys of Identity-Aware Proxy. */
    public volatile String iapKeys = "{\"keys\":[]}";

    record Answer(int status, String body) {
    }

    public FakeGoogle() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/", this::handle);
        server.start();
    }

    public GoogleAddresses addresses() {
        return GoogleAddresses.from(Map.of(GoogleAddresses.STAND_IN, "http://127.0.0.1:" + server.getAddress().getPort()));
    }

    public void answerFirst(String part, int status, String body, int times) {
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
                : address.equals("/iap/verify/public_key-jwk") ? new Answer(200, iapKeys)
                : ("Bearer " + TOKEN).equals(exchange.getRequestHeaders().getFirst("Authorization"))
                        ? api(address, new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8),
                                exchange.getRequestHeaders().getFirst("X-Goog-Request-Reason"))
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

    /** Changes the policy as somebody in the console would: the etag changes. */
    public synchronized void changePolicy(java.util.function.Consumer<ObjectNode> change) {
        ObjectNode next = policy.deepCopy();
        change.accept(next);
        next.put("etag", "BwY" + ++etags);
        policy = next;
    }

    private synchronized Answer iam(String address, String body) {
        if (address.endsWith(":getIamPolicy")) {
            return new Answer(200, policy.toString());
        }
        JsonNode sent = JsonMappers.standard().readTree(body).path("policy");
        if (!sent.path("etag").asString("").equals(policy.path("etag").asString(""))) {
            return new Answer(409, "{\"error\":{\"code\":409,\"message\":\"There were concurrent policy changes.\",\"status\":\"ABORTED\"}}");
        }
        for (JsonNode binding : sent.path("bindings")) {
            for (JsonNode member : binding.path("members")) {
                if (unknownAccounts.contains(member.asString(""))) {
                    return new Answer(400, "{\"error\":{\"code\":400,\"message\":\"User " + member.asString("")
                            .substring(5) + " does not exist.\",\"status\":\"INVALID_ARGUMENT\"}}");
                }
            }
        }
        written.add(sent);
        ObjectNode next = (ObjectNode) sent.deepCopy();
        next.put("etag", "BwY" + ++etags);
        policy = next;
        return new Answer(200, policy.toString());
    }

    private Answer api(String address, String body, String reason) {
        asked.add(address);
        whenAsked.run();
        for (Map.Entry<String, Deque<Answer>> entry : before.entrySet()) {
            if (address.contains(entry.getKey()) && !entry.getValue().isEmpty()) {
                return entry.getValue().poll();
            }
        }
        if (address.contains("IamPolicy")) {
            return iam(address, body);
        }
        if (address.startsWith("/compute/v1/")) {
            return compute(address, body, reason);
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

    private Answer compute(String address, String body, String reason) {
        if (address.endsWith("/getHealth")) {
            return body.contains("/instanceGroups/")
                    ? new Answer(200, "{\"healthStatus\":[{\"healthState\":\"" + health + "\"}]}") : new Answer(400, "{}");
        }
        if (address.matches(".*/start\\?requestId=[0-9a-f-]{36}")) {
            starts.add(reason);
            return new Answer(200, "{\"status\":\"RUNNING\"}");
        }
        return address.matches(".*/instances/[a-z-]+") ? new Answer(200, machine) : new Answer(404, "{}");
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
