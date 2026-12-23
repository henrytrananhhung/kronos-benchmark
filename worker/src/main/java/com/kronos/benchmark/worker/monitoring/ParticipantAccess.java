package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.access.AccessAuditEntry;
import com.kronos.benchmark.core.model.access.AccessChangeRequest;
import com.kronos.benchmark.core.model.access.AccessChangeResult;
import com.kronos.benchmark.core.model.access.AccessChangeResult.Kind;
import com.kronos.benchmark.core.model.access.AccessChangeResult.Outcome;
import com.kronos.benchmark.core.model.access.AccessChangeResult.Refusal;
import com.kronos.benchmark.core.model.access.ParticipantSnapshot;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Lists the participants of Kronos from the IAP policy of the portal and applies the changes that administrators ask
 * for in the portal (decision 107). It runs on a thread of its own inside the monitor: a slow or failing call to IAP never
 * holds up the collection of measurements, and its sign of life is a file of its own, so it never makes the monitor
 * unhealthy.
 */
public final class ParticipantAccess {

    private static final Logger LOG = LoggerFactory.getLogger(ParticipantAccess.class);
    static final Duration STEP = Duration.ofSeconds(5);
    static final Duration REFRESH = Duration.ofSeconds(60);
    static final Duration BUDGET = Duration.ofSeconds(60);
    static final Duration MAX_AGE = Duration.ofMinutes(10);
    static final Duration KEEP_RESULTS = Duration.ofDays(30);
    static final int TRIES = 5;
    private static final String JSON = ".json";
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9-]{1,64}");
    private static final Pattern EMAIL = Pattern.compile("[a-z0-9._%+-]+@[a-z0-9-]+(\\.[a-z0-9-]+)+");
    private static final Pattern RESOURCE = Pattern.compile("projects/[0-9]+/iap_web/compute/services/[A-Za-z0-9_-]+");

    private final DataLayout data;
    private final GoogleClient client;
    private final Clock clock;
    private final Settings settings;
    private final Duration pause;
    private Instant lastRead = Instant.EPOCH;
    private String knownEtag;
    private Set<String> knownMembers;
    private Instant changedOutsideAt;

    /**
     * @param resource       the IAP resource of the portal, {@code projects/<number>/iap_web/compute/services/<id>}
     * @param domains        domains whose accounts may be participants, lower case
     * @param changesEnabled false: only list
     * @param accessFile     {@code access.json}, for the administrators
     */
    public record Settings(String resource, List<String> domains, boolean changesEnabled, Path accessFile) {

        /** Empty when the deployment names no resource or no domain: then there is nothing to read. */
        public static Optional<Settings> from(Map<String, String> variables) {
            String resource = variables.getOrDefault("KRONOS_IAP_RESOURCE", "").trim();
            List<String> domains = Arrays.stream(variables.getOrDefault("KRONOS_PARTICIPANT_DOMAINS", "").split(","))
                    .map(domain -> domain.trim().toLowerCase(Locale.ROOT)).filter(domain -> !domain.isEmpty())
                    .distinct().toList();
            if (resource.isEmpty() || domains.isEmpty()) {
                return Optional.empty();
            }
            if (!RESOURCE.matcher(resource).matches()) {
                throw new KronosException("KRONOS_IAP_RESOURCE is not an IAP resource of a backend service");
            }
            return Optional.of(new Settings(resource, domains,
                    "enabled".equals(variables.getOrDefault("KRONOS_ACCESS_CHANGES", "disabled")),
                    Path.of(variables.getOrDefault("KRONOS_ACCESS_FILE", "/config/access.json"))));
        }
    }

    /** With a client of its own: the token of the monitoring thread is never shared between threads. */
    public static ParticipantAccess create(DataLayout data, GoogleAddresses addresses, Settings settings) {
        return new ParticipantAccess(data, new GoogleClient(addresses, Duration.ofSeconds(2)), Clock.systemUTC(),
                settings, Duration.ofSeconds(1));
    }

    ParticipantAccess(DataLayout data, GoogleClient client, Clock clock, Settings settings, Duration pause) {
        this.data = data;
        this.client = client;
        this.clock = clock;
        this.settings = settings;
        this.pause = pause;
        read(data.participants(), ParticipantSnapshot.class).ifPresent(earlier -> {
            knownEtag = earlier.etag();
            changedOutsideAt = earlier.changedOutsideAt();
        });
    }

    /** Runs until the thread is interrupted. Nothing that goes wrong here leaves this method before that. */
    public void watch() {
        LOG.info("Participant access: reading {}, changes {}", settings.resource(),
                settings.changesEnabled() ? "enabled" : "disabled");
        try {
            while (!Thread.currentThread().isInterrupted()) {
                step();
                Thread.sleep(STEP);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** One cycle: sign of life, waiting changes within the budget, a fresh reading when it is due. */
    void step() {
        Instant start = clock.instant();
        safely("heartbeat", () -> JsonFiles.write(data.accessHeartbeat(), new Heartbeat(start, null)));
        boolean changed = false;
        for (String id : names(data.accessRequests())) {
            if (Duration.between(start, clock.instant()).compareTo(BUDGET) >= 0) {
                break;
            }
            if (ID.matcher(id).matches() && Files.notExists(data.accessChange(id))) {
                changed |= Boolean.TRUE.equals(attempt(id, () -> process(id)));
            }
        }
        if (changed || !lastRead.plus(REFRESH).isAfter(clock.instant())) {
            safely("reading", this::refresh);
        }
        safely("results", this::forgetOldResults);
    }

    /** @return whether the policy may have changed */
    private boolean process(String id) {
        Optional<AccessChangeRequest> found;
        try {
            found = read(data.accessRequest(id), AccessChangeRequest.class);
        } catch (KronosException e) {
            finish(new AccessChangeResult(id, clock.instant(), Refusal.INVALID, List.of()),
                    new AccessChangeRequest(id, null, null, List.of(), List.of()));
            return false;
        }
        if (found.isEmpty()) {
            return false;
        }
        AccessChangeRequest request = found.get();
        Instant now = clock.instant();
        Refusal refusal = refusal(request, id, now);
        if (refusal != null) {
            finish(new AccessChangeResult(id, now, refusal, List.of()), request);
            return false;
        }
        Set<String> admins = admins();
        Map<String, Outcome> outcomes = new LinkedHashMap<>();
        List<String> add = new ArrayList<>();
        List<String> remove = new ArrayList<>();
        sort(request.remove(), remove, admins, outcomes, request.add());
        sort(request.add(), add, admins, outcomes, request.remove());
        boolean tried = !add.isEmpty() || !remove.isEmpty();
        if (tried) {
            // A change by somebody else since the last reading is recorded before Kronos changes anything.
            refresh();
            outcomes.putAll(apply(add, remove));
        }
        refresh();
        List<Outcome> ordered = Stream.concat(request.add().stream(), request.remove().stream())
                .map(email -> email.trim().toLowerCase(Locale.ROOT)).distinct()
                .map(email -> outcomes.getOrDefault(email, new Outcome(email, Kind.REFUSED, "Not an address")))
                .toList();
        finish(new AccessChangeResult(id, clock.instant(), null, ordered), request);
        return tried;
    }

    private Refusal refusal(AccessChangeRequest request, String id, Instant now) {
        int size = request.add().size() + request.remove().size();
        if (!id.equals(request.id()) || size == 0 || size > AccessChangeRequest.MOST || request.requestedAt() == null) {
            return Refusal.INVALID;
        }
        if (request.requestedAt().plus(MAX_AGE).isBefore(now)) {
            return Refusal.EXPIRED;
        }
        if (request.actor() == null || !admins().contains(request.actor().toLowerCase(Locale.ROOT))) {
            return Refusal.NOT_ADMIN;
        }
        if (!settings.changesEnabled()) {
            return Refusal.CHANGES_DISABLED;
        }
        return accessFile().has("participants") ? Refusal.PARTICIPANTS_IN_ACCESS_FILE : null;
    }

    /** Checks each address; what may be changed goes into {@code into}, every refusal into {@code outcomes}. */
    private void sort(List<String> asked, List<String> into, Set<String> admins, Map<String, Outcome> outcomes,
            List<String> other) {
        Set<String> opposite = other.stream().map(email -> email.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        for (String raw : asked) {
            String email = raw.trim().toLowerCase(Locale.ROOT);
            if (!EMAIL.matcher(email).matches()) {
                outcomes.put(email, new Outcome(raw, Kind.REFUSED, "Not an address"));
            } else if (opposite.contains(email)) {
                outcomes.put(email, new Outcome(email, Kind.REFUSED, "Both added and removed in one change"));
            } else if (admins.contains(email)) {
                outcomes.put(email, new Outcome(email, Kind.IS_ADMIN, null));
            } else if (!IapPolicy.inDomains(email, settings.domains())) {
                outcomes.put(email, new Outcome(email, Kind.DOMAIN_NOT_ALLOWED, null));
            } else if (!into.contains(email)) {
                into.add(email);
            }
        }
    }

    /** The whole change at once; if Google refuses it as invalid, one address after another. */
    private Map<String, Outcome> apply(List<String> add, List<String> remove) {
        Change whole = change(add, remove);
        if (whole.refusal == null || whole.status != 400 || add.size() + remove.size() == 1) {
            return whole.outcomes(add, remove);
        }
        Map<String, Outcome> outcomes = new LinkedHashMap<>();
        for (String email : remove) {
            outcomes.putAll(change(List.of(), List.of(email)).outcomes(List.of(), List.of(email)));
        }
        for (String email : add) {
            outcomes.putAll(change(List.of(email), List.of()).outcomes(List.of(email), List.of()));
        }
        return outcomes;
    }

    /**
     * Reads, changes and writes the policy with its etag. When somebody else changed it in between, Google answers 409
     * and this reads it again, up to {@link #TRIES} times.
     */
    private Change change(List<String> add, List<String> remove) {
        Duration wait = pause;
        for (int tried = 1; ; tried++) {
            GoogleClient.Answer current = getPolicy();
            if (!current.ok()) {
                return Change.refused(current.status(), current.message());
            }
            notice(current.body());
            IapPolicy.Edit edit = IapPolicy.change(current.body(), add, remove);
            if (!edit.changed()) {
                return Change.done(edit.outcomes());
            }
            ObjectNode body = JsonMappers.standard().createObjectNode();
            body.set("policy", edit.policy());
            GoogleClient.Answer written = client.post(client.addresses().iap(), "/v1/" + settings.resource()
                    + ":setIamPolicy", body);
            if (written.ok()) {
                // Kronos's own change: the next reading compares with this.
                knownEtag = written.body().path("etag").asString(null);
                knownMembers = IapPolicy.read(edit.policy(), admins(), settings.domains()).members();
                return Change.done(edit.outcomes());
            }
            if (written.status() != 409 || tried == TRIES) {
                LOG.warn("Participant access: Google refused a change with HTTP {}", written.status());
                return Change.refused(written.status(), written.status() == 409
                        ? "The policy kept changing at the same time; try again" : written.message());
            }
            sleep(wait);
            wait = wait.multipliedBy(2);
        }
    }

    private record Change(Map<String, Kind> done, int status, String refusal) {

        static Change done(Map<String, Kind> outcomes) {
            return new Change(outcomes, 200, null);
        }

        static Change refused(int status, String reason) {
            return new Change(Map.of(), status, reason);
        }

        Map<String, Outcome> outcomes(List<String> add, List<String> remove) {
            Map<String, Outcome> outcomes = new LinkedHashMap<>();
            Stream.concat(remove.stream(), add.stream()).forEach(email -> outcomes.put(email, refusal == null
                    ? new Outcome(email, done.get(email), null) : new Outcome(email, Kind.REFUSED, refusal)));
            return outcomes;
        }
    }

    private GoogleClient.Answer getPolicy() {
        ObjectNode body = JsonMappers.standard().createObjectNode();
        body.putObject("options").put("requestedPolicyVersion", 3);
        return client.post(client.addresses().iap(), "/v1/" + settings.resource() + ":getIamPolicy", body);
    }

    /** Reads the policy and writes the snapshot. */
    private void refresh() {
        GoogleClient.Answer answer = getPolicy();
        Instant now = clock.instant();
        if (!answer.ok()) {
            LOG.warn("Participant access: cannot read the IAP policy, HTTP {}", answer.status());
            return;
        }
        String etag = answer.body().path("etag").asString("");
        IapPolicy.Reading reading = notice(answer.body());
        lastRead = now;
        JsonFiles.write(data.participants(), new ParticipantSnapshot(now, etag, settings.changesEnabled(),
                settings.domains(), reading.participants(), reading.outside(), reading.otherRoles(), changedOutsideAt));
    }

    /**
     * Every reading, also the one inside a change: an etag other than the last one Kronos read or wrote means that
     * somebody changed the policy outside Kronos, also while a change of Kronos waited for its turn.
     */
    private IapPolicy.Reading notice(JsonNode policy) {
        String etag = policy.path("etag").asString("");
        IapPolicy.Reading reading = IapPolicy.read(policy, admins(), settings.domains());
        if (knownEtag != null && !knownEtag.equals(etag)) {
            Instant now = clock.instant();
            changedOutsideAt = now;
            audit(new AccessAuditEntry(now, null, "CHANGED_OUTSIDE_KRONOS", null, difference(reading.members())));
            LOG.warn("Participant access: the IAP policy changed without a request of Kronos");
        }
        knownEtag = etag;
        knownMembers = reading.members();
        return reading;
    }

    private String difference(Set<String> members) {
        if (knownMembers == null) {
            return "seen after a restart of the monitor";
        }
        Set<String> added = new TreeSet<>(members);
        added.removeAll(knownMembers);
        Set<String> removed = new TreeSet<>(knownMembers);
        removed.removeAll(members);
        if (added.isEmpty() && removed.isEmpty()) {
            return "other roles or settings of the policy";
        }
        List<String> parts = new ArrayList<>();
        if (!added.isEmpty()) {
            parts.add("added: " + String.join(", ", added));
        }
        if (!removed.isEmpty()) {
            parts.add("removed: " + String.join(", ", removed));
        }
        return String.join("; ", parts);
    }

    private void finish(AccessChangeResult result, AccessChangeRequest request) {
        Instant now = result.finishedAt();
        if (result.refusal() != null) {
            audit(new AccessAuditEntry(now, request.actor(), "REQUEST_REFUSED", null, result.refusal().name()));
            LOG.info("Participant access: request {} refused, {}", result.id(), result.refusal());
        } else {
            for (Outcome outcome : result.outcomes()) {
                audit(new AccessAuditEntry(now, request.actor(), "PARTICIPANT_" + outcome.kind(), outcome.email(),
                        outcome.reason()));
            }
            LOG.info("Participant access: request {} done, {} address(es)", result.id(), result.outcomes().size());
        }
        JsonFiles.write(data.accessChange(result.id()), result);
    }

    private void audit(AccessAuditEntry entry) {
        Path file = data.accessAudit(YearMonth.from(entry.at().atZone(ZoneOffset.UTC)));
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, JsonMappers.standard().writeValueAsString(entry) + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new KronosException("Cannot write the access audit", e);
        }
    }

    /** Administrators from {@code access.json}, read each time: a removed one loses the right at once. */
    private Set<String> admins() {
        Set<String> admins = new LinkedHashSet<>();
        for (JsonNode admin : accessFile().path("admins")) {
            admins.add(admin.asString("").trim().toLowerCase(Locale.ROOT));
        }
        admins.remove("");
        return admins;
    }

    private JsonNode accessFile() {
        try {
            return JsonMappers.standard().readTree(settings.accessFile().toFile());
        } catch (RuntimeException e) {
            throw new KronosException("Cannot read " + settings.accessFile(), e);
        }
    }

    /** Results whose request the portal has deleted, after a month. */
    private void forgetOldResults() {
        Instant limit = clock.instant().minus(KEEP_RESULTS);
        for (String id : names(data.accessChanges())) {
            if (Files.notExists(data.accessRequest(id))) {
                read(data.accessChange(id), AccessChangeResult.class)
                        .filter(result -> result.finishedAt() == null || result.finishedAt().isBefore(limit))
                        .ifPresent(result -> delete(data.accessChange(id)));
            }
        }
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new KronosException("Cannot delete " + file, e);
        }
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KronosException("Interrupted");
        }
    }

    private static void safely(String what, Runnable work) {
        attempt(what, () -> {
            work.run();
            return null;
        });
    }

    /** One failure is logged and tried again in the next cycle; it never ends the thread. */
    private static <T> T attempt(String what, java.util.function.Supplier<T> work) {
        try {
            return work.get();
        } catch (KronosException | GoogleException e) {
            LOG.warn("Participant access, {}: {}", what, e.getMessage());
        } catch (RuntimeException e) {
            LOG.error("Participant access, {}: internal error {}", what, e.getClass().getName());
        }
        return null;
    }

    private static <T> Optional<T> read(Path file, Class<T> type) {
        try {
            return Files.isRegularFile(file) ? Optional.of(JsonFiles.read(file, type)) : Optional.empty();
        } catch (KronosException e) {
            if (Files.exists(file)) {
                throw e;
            }
            return Optional.empty();
        }
    }

    private static List<String> names(Path directory) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(JSON))
                    .map(name -> name.substring(0, name.length() - JSON.length())).sorted().toList();
        } catch (IOException e) {
            throw new KronosException("Cannot read " + directory, e);
        }
    }
}
