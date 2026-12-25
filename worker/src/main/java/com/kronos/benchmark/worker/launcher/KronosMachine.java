package com.kronos.benchmark.worker.launcher;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.worker.launcher.Status.State;
import com.kronos.benchmark.worker.monitoring.GoogleClient;
import com.kronos.benchmark.worker.monitoring.GoogleException;
import com.kronos.benchmark.worker.monitoring.IapPolicy;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;

/**
 * The VM of Kronos, as Google sees it. This class reads its state and starts it. It cannot stop it, because only the VM
 * itself knows whether work is unfinished (decision 112). One thread at a time, so two presses make one start.
 */
@Slf4j
@RequiredArgsConstructor
final class KronosMachine {

    /** {@code backup.sh restore} puts it on the VM while it exchanges the disks. A marked VM is not started here. */
    static final String MAINTENANCE_LABEL = "kronos-maintenance";
    /** A start takes about 2 minutes. Much later, something is wrong. */
    static final Duration LONGEST_START = Duration.ofMinutes(5);
    /** Kronos closes about 20 seconds before Google says that the VM stops. Much later, something is wrong. */
    static final Duration LONGEST_SILENCE = Duration.ofMinutes(2);
    /** For so long after a start, Google may still say that the VM is off. */
    static final Duration SEEN_LATE = Duration.ofSeconds(30);
    /** All open pages share one reading for so long. */
    static final Duration SHARED = Duration.ofSeconds(2);

    /** What became of somebody's wish to start Kronos. */
    enum Start {
        DONE,
        /** It is on, starting, switching off or in maintenance. The page says which. */
        NOT_OFF,
        NO_ACCESS,
        ACCESS_UNKNOWN,
        FAILED
    }

    private final GoogleClient google;
    private final LauncherSettings settings;
    private final InstantSource clock;
    private Status last;
    private Instant lastRead;
    /** The last start from here, until the VM is seen on. */
    private Instant asked;
    /** The start of the VM after which the portal has answered. */
    private Instant answered;
    /** Since when the portal has not answered on a running VM. */
    private Instant silent;

    synchronized Status status() {
        Instant now = clock.instant();
        if (last == null || !lastRead.plus(SHARED).isAfter(now)) {
            last = read();
            lastRead = now;
        }
        return last;
    }

    /** Asks Google at this moment whether the person has access and whether the VM is off. Only then it is started. */
    synchronized Start start(String person) {
        try {
            GoogleClient.Answer policy = IapPolicy.fetch(google, settings.access());
            if (!policy.ok()) {
                LOG.warn("Not started for {}: HTTP {} instead of the people with access", person, policy.status());
                return Start.ACCESS_UNKNOWN;
            }
            if (!IapPolicy.admits(policy.body(), person)) {
                LOG.info("Not started: {} has no access to Kronos", person);
                return Start.NO_ACCESS;
            }
            Status now = read();
            if (!now.mayBeStarted()) {
                LOG.info("Not started for {}: {}", person, now.state());
                return now.state() == State.UNKNOWN ? Start.FAILED : Start.NOT_OFF;
            }
            // With the ID, Google ignores the same request when it arrives a second time.
            GoogleClient.Answer answer = google.post(google.addresses().compute(),
                    "/compute/v1/" + settings.machine() + "/start?requestId=" + UUID.randomUUID(),
                    "Kronos started by " + person);
            if (!answer.ok()) {
                LOG.warn("Google did not start Kronos for {}: HTTP {}, {}", person, answer.status(), answer.message());
                return Start.FAILED;
            }
            LOG.info("Started by {}", person);
            asked = clock.instant();
            return Start.DONE;
        } catch (GoogleException e) {
            LOG.warn("Not started for {}: {}", person, e.getMessage());
            return Start.FAILED;
        } finally {
            last = null;
        }
    }

    private Status read() {
        try {
            JsonNode machine = google.get(google.addresses().compute(), "/compute/v1/" + settings.machine(), Map.of());
            boolean marked = machine.path("labels").has(MAINTENANCE_LABEL);
            String state = machine.path("status").asString("");
            return switch (state) {
                case "TERMINATED" -> marked ? Status.of(State.MAINTENANCE) : off();
                case "PENDING", "PROVISIONING", "STAGING" -> new Status(State.MACHINE_STARTING, since(asked));
                case "RUNNING" -> running(machine, marked);
                case "PENDING_STOP", "STOPPING" -> Status.of(State.STOPPING);
                case "REPAIRING" -> Status.of(State.NOT_ANSWERING);
                default -> throw new KronosException("the state of the VM is '" + state + "'");
            };
        } catch (GoogleException | KronosException e) {
            LOG.warn("Nothing is known about Kronos: {}", e.getMessage());
            return Status.of(State.UNKNOWN);
        }
    }

    private Status off() {
        Duration since = since(asked);
        if (since == null || since.compareTo(LONGEST_START) >= 0) {
            return Status.of(State.OFF);
        }
        return since.compareTo(SEEN_LATE) < 0 ? new Status(State.MACHINE_STARTING, since) : Status.of(State.DID_NOT_START);
    }

    private Status running(JsonNode machine, boolean marked) {
        asked = null;
        Instant start = startOf(machine);
        Duration since = since(start);
        if (portalAnswers()) {
            answered = start;
            silent = null;
            return new Status(State.ON, since);
        }
        if (silent == null) {
            silent = clock.instant();
        }
        if (marked) {
            return Status.of(State.MAINTENANCE);
        }
        if (since != null && since.compareTo(LONGEST_START) < 0 && !start.equals(answered)) {
            return new Status(State.KRONOS_STARTING, since);
        }
        return Status.of(since(silent).compareTo(LONGEST_SILENCE) < 0 ? State.CLOSED : State.NOT_ANSWERING);
    }

    /** Whether the load balancer sees the portal, as its health check does every 10 seconds. */
    private boolean portalAnswers() {
        GoogleClient.Answer answer = google.post(google.addresses().compute(),
                "/compute/v1/" + settings.backend() + "/getHealth", JsonMappers.standard().createObjectNode()
                        .put("group", "https://www.googleapis.com/compute/v1/" + settings.group()));
        if (!answer.ok()) {
            throw new KronosException("HTTP " + answer.status() + " instead of the health of the portal");
        }
        return answer.body().path("healthStatus").valueStream()
                .anyMatch(health -> "HEALTHY".equals(health.path("healthState").asString("")));
    }

    private Duration since(Instant moment) {
        return moment == null ? null : Duration.between(moment, clock.instant());
    }

    private static Instant startOf(JsonNode machine) {
        try {
            return OffsetDateTime.parse(machine.path("lastStartTimestamp").asString("")).toInstant();
        } catch (DateTimeException e) {
            return null;
        }
    }
}
