package com.kronos.benchmark.worker.launcher;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.security.IapTokenVerifier;
import com.kronos.benchmark.worker.monitoring.GoogleAddresses;
import com.kronos.benchmark.worker.monitoring.GoogleClient;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.InstantSource;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.extern.slf4j.Slf4j;

/**
 * The page that shows whether Kronos is on and starts its VM (decision 113). It runs apart from the VM, on Cloud Run, so
 * that it answers while the VM is off. Identity-Aware Proxy signs everybody in first; like the portal, this class checks
 * the token itself. Everybody who gets here may look. Who may start Kronos is asked at every start.
 */
@Slf4j
public final class Launcher implements AutoCloseable {

    private static final int THREADS = 8;

    private final HttpServer server;
    private final ExecutorService threads = Executors.newFixedThreadPool(THREADS);
    private final IapTokenVerifier verifier;
    private final KronosMachine machine;
    private final LauncherPage page;

    /** @param location for a redirect, else null */
    private record Reply(int status, String body, int again, String location) {

        static Reply problem(int status, String title, String text) {
            return new Reply(status, LauncherPage.problem(title, text), 0, null);
        }

        static Reply toThePage() {
            return new Reply(303, "", 0, "/");
        }
    }

    /** Runs until the process ends. */
    public static Launcher start(Map<String, String> variables) {
        return start(variables, InstantSource.system());
    }

    static Launcher start(Map<String, String> variables, InstantSource clock) {
        LauncherSettings settings = LauncherSettings.from(variables);
        GoogleAddresses addresses = GoogleAddresses.from(variables);
        try {
            return new Launcher(HttpServer.create(
                    new InetSocketAddress(Integer.parseInt(variables.getOrDefault("PORT", "8080"))), 0),
                    IapTokenVerifier.forGoogle(URI.create(addresses.iapKeys()), settings.audience()),
                    new KronosMachine(new GoogleClient(addresses, Duration.ofMillis(200)), settings, clock),
                    new LauncherPage(settings.portal()));
        } catch (IOException e) {
            throw new KronosException("The launcher cannot listen: " + e.getMessage(), e);
        }
    }

    private Launcher(HttpServer server, IapTokenVerifier verifier, KronosMachine machine, LauncherPage page) {
        this.server = server;
        this.verifier = verifier;
        this.machine = machine;
        this.page = page;
        server.setExecutor(threads);
        server.createContext("/", this::handle);
        server.start();
        LOG.info("The launcher listens on port {}", port());
    }

    int port() {
        return server.getAddress().getPort();
    }

    private void handle(HttpExchange exchange) throws IOException {
        Reply reply;
        try {
            reply = reply(exchange.getRequestMethod(), exchange.getRequestURI().getPath(), exchange.getRequestHeaders());
        } catch (RuntimeException e) {
            LOG.error("Internal error", e);
            reply = Reply.problem(500, "Something went wrong", "Kronos was not changed. Reload the page.");
        }
        send(exchange, reply);
    }

    private Reply reply(String method, String path, Headers headers) {
        String person;
        try {
            person = verifier.verify(Objects.requireNonNullElse(headers.getFirst(IapTokenVerifier.HEADER), "")).email();
        } catch (IapTokenVerifier.InvalidTokenException e) {
            LOG.info("IAP token refused: {}", e.getMessage());
            return Reply.problem(401, "You are not signed in", "Reload the page to sign in with Google.");
        }
        boolean read = "GET".equals(method);
        if ("/".equals(path) && read) {
            return page(200, person, null);
        }
        if ("/start".equals(path) && "POST".equals(method)) {
            return start(person, headers.getFirst("Sec-Fetch-Site"));
        }
        // Also after a new sign-in, which turns the button's request into a GET.
        return "/start".equals(path) && read ? Reply.toThePage()
                : Reply.problem(404, "This page does not exist", "<a href=\"/\">Kronos</a>");
    }

    /** @param from where the browser says the request comes from. No website can change this header */
    private Reply start(String person, String from) {
        if (!"same-origin".equals(from)) {
            LOG.warn("Not started for {}: the request came from another website ({})", person, from);
            return page(403, person, "Not started: the request did not come from this page.");
        }
        return switch (machine.start(person)) {
            case DONE, NOT_OFF -> Reply.toThePage();
            case NO_ACCESS -> page(403, person,
                    "Not started: you have no access to Kronos. Ask a Kronos administrator for it.");
            case ACCESS_UNKNOWN -> page(503, person,
                    "Not started: Google Cloud did not say who has access to Kronos. Try again in a few minutes.");
            case FAILED -> page(503, person,
                    "Google Cloud did not confirm the start. Try again in a few minutes, or tell a Kronos administrator.");
        };
    }

    private Reply page(int status, String person, String notice) {
        Status kronos = machine.status();
        return new Reply(status, page.of(kronos, person, notice), LauncherPage.again(kronos.state()), null);
    }

    private static void send(HttpExchange exchange, Reply reply) throws IOException {
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "text/html; charset=utf-8");
        headers.set("Cache-Control", "no-store");
        // No form-action: with an old sign-in, the answer to the button is a redirect to Google, which Chrome would block.
        headers.set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; img-src data:;"
                + " base-uri 'none'; frame-ancestors 'none'");
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Referrer-Policy", "same-origin");
        if (reply.location() != null) {
            headers.set("Location", reply.location());
        }
        if (reply.again() > 0) {
            headers.set("Refresh", reply.again() + "; url=/");
        }
        byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
        try (exchange) {
            exchange.sendResponseHeaders(reply.status(), body.length == 0 ? -1 : body.length);
            if (body.length > 0) {
                exchange.getResponseBody().write(body);
            }
        }
    }

    @Override
    public void close() {
        server.stop(0);
        threads.shutdownNow();
    }
}
