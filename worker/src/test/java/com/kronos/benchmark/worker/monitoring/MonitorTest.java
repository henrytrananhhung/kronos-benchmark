package com.kronos.benchmark.worker.monitoring;

import static com.kronos.benchmark.worker.monitoring.CollectorsTest.at;
import static com.kronos.benchmark.worker.monitoring.CollectorsTest.window;
import static com.kronos.benchmark.worker.monitoring.FakeGoogle.PROJECT;
import static com.kronos.benchmark.worker.monitoring.FakeGoogle.buckets;
import static com.kronos.benchmark.worker.monitoring.FakeGoogle.decimal;
import static com.kronos.benchmark.worker.monitoring.FakeGoogle.whole;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.kronos.benchmark.core.model.monitoring.AccessCheckRequest;
import com.kronos.benchmark.core.model.monitoring.AccessCheckResult;
import com.kronos.benchmark.core.model.monitoring.DatabaseLink;
import com.kronos.benchmark.core.model.monitoring.LoadWindow;
import com.kronos.benchmark.core.model.monitoring.Metric;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.MonitoringResult;
import com.kronos.benchmark.core.model.monitoring.MonitoringTarget;
import com.kronos.benchmark.core.model.monitoring.ProjectDiscovery;
import com.kronos.benchmark.core.model.monitoring.Readiness;
import com.kronos.benchmark.core.model.monitoring.ResourceAccess;
import com.kronos.benchmark.core.model.monitoring.ResourceResult;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.monitoring.Snapshot;
import com.kronos.benchmark.core.model.monitoring.TargetState;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MonitorTest {

    private static final String RUN = "20261220-095900-abcdef";
    private static final MonitoringTarget TARGET = new MonitoringTarget(PROJECT, List.of(
            new MonitoredResource(ResourceType.CLOUD_RUN, "parking-api", "asia-southeast1"),
            new MonitoredResource(ResourceType.CLOUD_SQL, "parking-db", null)));
    private static final List<LoadWindow> LOAD =
            List.of(window("sustained-1", "10:00:27", "10:00:30", "10:03:30", "10:03:32"));

    @TempDir
    private Path root;
    private DataLayout data;
    private final FakeGoogle google = new FakeGoogle();
    private final MovingClock clock = new MovingClock();
    private Monitor monitor;

    private static final class MovingClock extends Clock {
        private Instant now = at("09:59:00");

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    @BeforeEach
    void start() {
        data = new DataLayout(root);
        monitor = newMonitor();
        google.configurations.put("/services/parking-api", service(2));
        google.configurations.put("/instances/parking-db", "{\"settings\":{\"tier\":\"db-custom-2-7680\"}}");
    }

    @AfterEach
    void stop() {
        google.close();
    }

    private Monitor newMonitor() {
        return new Monitor(data, new GoogleClient(google.addresses(), Duration.ofMillis(1)), clock);
    }

    private static String service(int cpu) {
        return "{\"template\":{\"containers\":[{\"resources\":{\"limits\":{\"cpu\":\"" + cpu + "\"}}}]}}";
    }

    private void everythingIsVisible() {
        Instant first = at("10:01:00");
        google.series.put("run.googleapis.com/request_count",
                List.of(whole("\"response_code_class\":\"2xx\"", first, 60, 60, 60, 60)));
        google.series.put("container/instance_count", List.of(whole("\"state\":\"active\"", first, 1, 2, 2, 1)));
        google.series.put("container/cpu/utilizations", List.of(buckets(at("10:02:00"), 0.5, 10)));
        google.series.put("container/memory/utilizations", List.of(buckets(at("10:02:00"), 0.5, 10)));
        google.series.put("database/cpu/utilization", List.of(decimal("", first, 0.5, 0.5, 0.5, 0.5)));
        google.series.put("database/memory/utilization", List.of(decimal("", first, 0.5, 0.5, 0.5, 0.5)));
        google.series.put("postgresql/num_backends", List.of(whole("", first, 5, 5, 5, 5)));
        google.series.put("instance/cpu/utilization", List.of(decimal("", first, 0.5, 0.5, 0.5, 0.5)));
        google.series.put("received_bytes_count", List.of(whole("", first, 60_000_000, 60_000_000)));
        google.series.put("sent_bytes_count", List.of(whole("", first, 60_000_000, 60_000_000)));
    }

    private MonitoringRequest request(String token, TargetState state, List<LoadWindow> load) {
        MonitoringRequest request = new MonitoringRequest("1", RUN, token, state, TARGET, load);
        JsonFiles.write(data.monitoringRequest(RUN), request);
        return request;
    }

    private MonitoringResult stepAt(String time) {
        clock.now = at(time);
        monitor.step();
        return result();
    }

    private MonitoringResult result() {
        return JsonFiles.read(data.monitoringResult(RUN), MonitoringResult.class);
    }

    private static ResourceResult resource(MonitoringResult result, String id) {
        return result.resources().stream().filter(resource -> resource.id().equals(id)).findFirst().orElseThrow();
    }

    private static Metric metric(MonitoringResult result, String resource, String id) {
        return resource(result, resource).executions().getFirst().metrics().stream()
                .filter(metric -> metric.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("a run is collected some minutes after its end, with the configuration from before and after the load")
    void wholeCollection() {
        MonitoringRequest started = request("a", TargetState.INCLUDED, null);
        MonitoringResult waiting = stepAt("09:59:10");
        assertThat(waiting.finished()).isFalse();
        assertThat(waiting.nextAttemptAt()).isNull();
        assertThat(resource(waiting, "cloud-run-1").snapshots()).hasSize(1);

        JsonFiles.write(data.monitoringRequest(RUN), started.withExecutions(LOAD));
        google.configurations.put("/services/parking-api", service(4));
        everythingIsVisible();
        MonitoringResult planned = stepAt("10:04:00");
        assertThat(planned.nextAttemptAt()).isEqualTo(at("10:10:32"));
        assertThat(google.asked).noneMatch(address -> address.contains("timeSeries"));

        assertThat(stepAt("10:10:31").attempts()).isZero();
        MonitoringResult collected = stepAt("10:10:33");

        assertThat(collected.finished()).isTrue();
        assertThat(collected.attempts()).isEqualTo(1);
        assertThat(collected.nextAttemptAt()).isNull();
        assertThat(collected.resources()).extracting(ResourceResult::id)
                .containsExactly("cloud-run-1", "cloud-sql-1", "kronos-vm");
        assertThat(metric(collected, "cloud-run-1", "requests").overall()).isEqualTo(1.0);
        assertThat(metric(collected, "kronos-vm", "sent").highestMinute()).isEqualTo(1.0);
        // Not essential and not there: the collection is complete, and nothing promises that it will still come.
        assertThat(metric(collected, "kronos-vm", "natDrops").missing()).isEqualTo(MissingReason.NO_DATA);
        assertThat(resource(collected, "cloud-run-1").snapshots()).extracting(
                snapshot -> snapshot.capturedAt(), snapshot -> snapshot.settings().getFirst().value()).containsExactly(
                        tuple(at("09:59:10"), "2"),
                        tuple(at("10:04:00"), "4"));

        int asked = google.asked.size();
        stepAt("11:00:00");
        assertThat(google.asked).hasSize(asked);
    }

    @Test
    @DisplayName("delayed values are asked for again, also by a monitor that was restarted, and what is there is kept")
    void delayedValues() {
        everythingIsVisible();
        List<String> requests = google.series.remove("run.googleapis.com/request_count");
        request("a", TargetState.INCLUDED, LOAD);
        stepAt("10:04:00");
        MonitoringResult first = stepAt("10:10:33");
        assertThat(first.finished()).isFalse();
        assertThat(first.nextAttemptAt()).isEqualTo(at("10:12:33"));
        assertThat(metric(first, "cloud-run-1", "requests").missing()).isEqualTo(MissingReason.NOT_YET_VISIBLE);

        monitor = newMonitor();
        google.series.put("run.googleapis.com/request_count", requests);
        google.answerFirst("container/cpu/utilizations", 403, "{}", 1);
        google.asked.clear();
        MonitoringResult second = stepAt("10:12:40");

        assertThat(second.finished()).isTrue();
        assertThat(second.attempts()).isEqualTo(2);
        assertThat(metric(second, "cloud-run-1", "requests").missing()).isNull();
        assertThat(metric(second, "cloud-run-1", "cpu").missing()).isNull();
        // The database was complete already.
        assertThat(google.asked).noneMatch(address -> address.contains("cloudsql"));
    }

    @Test
    @DisplayName("the attempts are limited, and then the rest has no data")
    void limitedAttempts() {
        request("a", TargetState.INCLUDED, LOAD);
        clock.now = at("10:04:00");
        for (int i = 0; i < 400; i++) {
            monitor.step();
            clock.now = clock.now.plusSeconds(10);
        }

        assertThat(result().finished()).isTrue();
        assertThat(result().attempts()).isEqualTo(RunCollection.MOST_ATTEMPTS);
        assertThat(metric(result(), "cloud-run-1", "requests").missing()).isEqualTo(MissingReason.NO_DATA);
    }

    @Test
    @DisplayName("a missing role ends the collection at once; collecting again after the grant completes it")
    void collectAgain() {
        everythingIsVisible();
        MonitoringRequest request = request("a", TargetState.INCLUDED, null);
        stepAt("09:59:10");
        JsonFiles.write(data.monitoringRequest(RUN), request.withExecutions(LOAD));
        stepAt("10:04:00");
        google.answerFirst("cloud_run_revision", 403, "{}", 100);
        MonitoringResult refused = stepAt("10:10:33");
        assertThat(refused.finished()).isTrue();
        assertThat(metric(refused, "cloud-run-1", "cpu").missing()).isEqualTo(MissingReason.NO_PERMISSION);
        assertThat(metric(refused, "cloud-sql-1", "cpu").missing()).isNull();

        google.before.clear();
        request("b", TargetState.INCLUDED, LOAD);
        stepAt("12:00:00");
        MonitoringResult again = stepAt("12:00:05");

        assertThat(again.token()).isEqualTo("b");
        assertThat(again.finished()).isTrue();
        assertThat(metric(again, "cloud-run-1", "cpu").missing()).isNull();
        // The configuration from the time of the run is worth more than today's.
        assertThat(resource(again, "cloud-run-1").snapshots()).extracting(snapshot -> snapshot.capturedAt())
                .containsExactly(at("09:59:10"), at("10:04:00"));
    }

    @Test
    @DisplayName("a report that is deleted in the middle of a collection never gets a result again")
    void deletedInTheMiddle() {
        everythingIsVisible();
        request("a", TargetState.INCLUDED, LOAD);
        stepAt("10:04:00");
        google.whenAsked = () -> {
            try {
                Files.deleteIfExists(data.monitoringRequest(RUN));
                Files.deleteIfExists(data.monitoringResult(RUN));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        };
        clock.now = at("10:10:33");
        monitor.step();

        assertThat(data.monitoringResult(RUN)).doesNotExist();
    }

    @Test
    @DisplayName("a result whose request was deleted while the monitor was stopped is deleted")
    void deletedWhileStopped() throws IOException {
        request("a", TargetState.INCLUDED, null);
        stepAt("09:59:10");
        Files.delete(data.monitoringRequest(RUN));

        monitor = newMonitor();
        monitor.step();

        assertThat(data.monitoringResult(RUN)).doesNotExist();
    }

    @Test
    @DisplayName("a withdrawn approval in the middle of a collection drops what was read of the application")
    void withdrawnInTheMiddle() {
        everythingIsVisible();
        request("a", TargetState.INCLUDED, LOAD);
        stepAt("10:04:00");
        google.whenAsked = () -> request("b", TargetState.WITHDRAWN, LOAD);
        clock.now = at("10:10:33");
        monitor.step();
        google.whenAsked = () -> { };
        assertThat(result().resources()).allSatisfy(resource -> assertThat(resource.executions()).isEmpty());

        google.asked.clear();
        stepAt("10:10:40");
        MonitoringResult result = stepAt("10:10:45");

        assertThat(result.finished()).isTrue();
        assertThat(result.resources()).extracting(ResourceResult::id).containsExactly("kronos-vm");
        assertThat(google.asked).noneMatch(address -> address.contains(PROJECT));
    }

    @Test
    @DisplayName("without settings, or with names that are no names, only the computer of Kronos is measured")
    void onlyKronos() {
        everythingIsVisible();
        request("a", TargetState.NOT_APPROVED, LOAD);
        stepAt("10:20:00");
        assertThat(stepAt("10:20:05").resources()).extracting(ResourceResult::id).containsExactly("kronos-vm");

        JsonFiles.write(data.monitoringRequest(RUN), new MonitoringRequest("1", RUN, "b", TargetState.INCLUDED,
                new MonitoringTarget(PROJECT, List.of(new MonitoredResource(ResourceType.CLOUD_RUN,
                        "x\" OR resource.type=\"gce_instance", "asia-southeast1"))), LOAD));
        stepAt("10:21:00");
        assertThat(stepAt("10:21:05").resources()).extracting(ResourceResult::id).containsExactly("kronos-vm");
    }

    @Test
    @DisplayName("a run without any load is finished without asking for measurements")
    void withoutLoad() {
        request("a", TargetState.INCLUDED, List.of());

        assertThat(stepAt("10:04:00").finished()).isTrue();
        assertThat(google.asked).noneMatch(address -> address.contains("timeSeries"));
    }

    @Test
    @DisplayName("the access check names what is missing for each resource, and keeps no text of Google")
    void accessCheck() throws IOException {
        google.answerFirst("/instances/parking-db", 403, "{\"error\":{\"message\":\"caller has no access\"}}", 1);
        JsonFiles.write(data.accessCheckRequest("citypark"), new AccessCheckRequest("c", TARGET));
        monitor.step();

        AccessCheckResult answer = JsonFiles.read(data.accessCheckResult("citypark"), AccessCheckResult.class);
        assertThat(answer.token()).isEqualTo("c");
        assertThat(answer.resources()).containsExactly(
                new ResourceAccess(TARGET.resources().getFirst(), null, null),
                new ResourceAccess(TARGET.resources().getLast(), MissingReason.NO_PERMISSION, null));

        google.asked.clear();
        monitor.step();
        assertThat(google.asked).isEmpty();
    }

    @Test
    @DisplayName("the token is in no file")
    void noToken() throws IOException {
        everythingIsVisible();
        JsonFiles.write(data.accessCheckRequest("citypark"), new AccessCheckRequest("c", TARGET));
        request("a", TargetState.INCLUDED, LOAD);
        stepAt("10:04:00");
        stepAt("10:10:33");

        try (Stream<Path> files = Files.walk(root)) {
            assertThat(files.filter(Files::isRegularFile).toList()).hasSize(5).allSatisfy(file ->
                    assertThat(Files.readString(file)).doesNotContain("secret-token", "ya29"));
        }
    }

    @Test
    @DisplayName("the access check lists what else the project holds of the required kinds, the linked Cloud SQL instances, "
            + "and what it could not list; it never looks for Redis")
    void discovery() {
        google.configurations.put("/services/parking-api", """
                {"template":{"volumes":[{"cloudSqlInstance":{"instances":["parking-project-1:asia-southeast1:parking-db",
                 "parking-project-1:asia-southeast1:audit-db"]}}]}}""");
        google.configurations.put("/v2/projects/" + PROJECT + "/locations/-/services", """
                {"services":[{"name":"projects/x/locations/asia-southeast1/services/parking-api"},
                 {"name":"projects/x/locations/asia-southeast1/services/parking-worker"}]}""");
        google.configurations.put("/v1/projects/" + PROJECT + "/instances",
                "{\"items\":[{\"name\":\"parking-db\"},{\"name\":\"audit-db\"}]}");
        JsonFiles.write(data.accessCheckRequest("citypark"), new AccessCheckRequest("c", TARGET));
        monitor.step();

        ProjectDiscovery discovery =
                JsonFiles.read(data.accessCheckResult("citypark"), AccessCheckResult.class).discovery();
        assertThat(discovery.found()).extracting(MonitoredResource::type, MonitoredResource::name).containsExactly(
                tuple(ResourceType.CLOUD_RUN, "parking-api"), tuple(ResourceType.CLOUD_RUN, "parking-worker"),
                tuple(ResourceType.CLOUD_SQL, "parking-db"), tuple(ResourceType.CLOUD_SQL, "audit-db"));
        assertThat(discovery.linked()).extracting(DatabaseLink::instance).containsExactly("parking-db", "audit-db");
        assertThat(discovery.unlisted()).isEmpty();
        assertThat(google.asked).noneMatch(address -> address.contains("/locations/-/instances"));

        google.answerFirst("/v1/projects/" + PROJECT + "/instances", 403, "{}", 3);
        JsonFiles.write(data.accessCheckRequest("citypark"), new AccessCheckRequest("d", TARGET));
        monitor.step();
        assertThat(JsonFiles.read(data.accessCheckResult("citypark"), AccessCheckResult.class).discovery().unlisted())
                .containsKey(ResourceType.CLOUD_SQL);
    }

    private MonitoringRequest official(String token, TargetState state) {
        MonitoringRequest request = new MonitoringRequest("1", RUN, token, state, TARGET, null, true);
        JsonFiles.write(data.monitoringRequest(RUN), request);
        return request;
    }

    private Readiness readiness() {
        return JsonFiles.read(data.monitoringReadiness(RUN), Readiness.class);
    }

    @Test
    @DisplayName("while an official run waits, the monitor confirms every minute that it can read everything, Kronos included")
    void readinessOfAnOfficialRun() {
        everythingIsVisible();
        google.series.put("database/cpu/utilization", List.of(decimal("", at("09:57:00"), 0.5)));
        official("a", TargetState.INCLUDED);
        stepAt("09:59:00");

        Readiness answer = readiness();
        assertThat(answer.ready()).isTrue();
        assertThat(answer.token()).isEqualTo("a");
        assertThat(answer.resources()).extracting(entry -> entry.resource().type())
                .containsExactly(ResourceType.CLOUD_RUN, ResourceType.CLOUD_SQL, ResourceType.KRONOS_VM);

        google.answerFirst("/instances/parking-db", 403, "{}", 10);
        stepAt("09:59:30");
        assertThat(readiness().ready()).as("an answer is kept for a minute").isTrue();
        stepAt("10:00:01");
        assertThat(readiness().ready()).isFalse();
        assertThat(readiness().resources().get(1).configuration()).isEqualTo(MissingReason.NO_PERMISSION);
    }

    @Test
    @DisplayName("a Redis instance that cannot be read is reported, and the official run is ready all the same")
    void readinessWithoutRedis() {
        everythingIsVisible();
        List<MonitoredResource> resources = new ArrayList<>(TARGET.resources());
        resources.add(new MonitoredResource(ResourceType.REDIS, "parking-cache", "asia-southeast1"));
        JsonFiles.write(data.monitoringRequest(RUN), new MonitoringRequest("1", RUN, "a", TargetState.INCLUDED,
                new MonitoringTarget(PROJECT, resources), null, true));
        google.answerFirst("/instances/parking-cache", 403, "{}", 10);
        stepAt("09:59:00");

        assertThat(readiness().ready()).isTrue();
        assertThat(readiness().resources()).filteredOn(entry -> !entry.readable())
                .extracting(entry -> entry.resource().type()).containsExactly(ResourceType.REDIS);
    }

    @Test
    @DisplayName("while an official run runs, every reading is kept: the same configuration as a moment, a change as a new "
            + "snapshot, so that each execution has one before and after it")
    void readingsWhileTheRunRuns() {
        everythingIsVisible();
        official("a", TargetState.INCLUDED);
        MonitoringResult begun = stepAt("09:59:00");
        assertThat(resource(begun, "cloud-run-1").snapshots()).hasSize(1);

        stepAt("10:00:01");
        google.configurations.put("/services/parking-api", service(4));
        MonitoringResult result = stepAt("10:01:02");

        List<Snapshot> service = resource(result, "cloud-run-1").snapshots();
        assertThat(service).hasSize(2);
        assertThat(service.getFirst().readAgainAt()).containsExactly(at("10:00:01"));
        assertThat(service.getLast().capturedAt()).isEqualTo(at("10:01:02"));
        assertThat(service.getLast().settings()).isNotEqualTo(service.getFirst().settings());
        assertThat(resource(result, "cloud-sql-1").snapshots()).singleElement()
                .satisfies(snapshot -> assertThat(snapshot.readAgainAt()).containsExactly(at("10:00:01"), at("10:01:02")));
        assertThat(resource(result, "kronos-vm").snapshots()).singleElement()
                .satisfies(snapshot -> assertThat(snapshot.readings()).hasSize(3));

        stepAt("10:01:30");
        assertThat(resource(result(), "cloud-sql-1").snapshots().getFirst().readAgainAt())
                .as("an answer is kept for a minute, and so is the reading").hasSize(2);
    }

    @Test
    @DisplayName("a withdrawn approval is never ready, and a new token is answered at once")
    void readinessFollowsTheToken() {
        everythingIsVisible();
        official("a", TargetState.INCLUDED);
        stepAt("09:59:00");
        official("b", TargetState.WITHDRAWN);
        stepAt("09:59:05");

        assertThat(readiness().token()).isEqualTo("b");
        assertThat(readiness().ready()).isFalse();
        assertThat(readiness().problem()).contains("not approved");
    }

    @Test
    @DisplayName("no readiness for runs that need no evidence, nor after the end; it goes with the request")
    void readinessOnlyWhileWaiting() throws IOException {
        everythingIsVisible();
        request("a", TargetState.INCLUDED, null);
        stepAt("09:59:00");
        assertThat(data.monitoringReadiness(RUN)).doesNotExist();

        official("b", TargetState.INCLUDED);
        stepAt("09:59:05");
        assertThat(data.monitoringReadiness(RUN)).exists();
        Files.delete(data.monitoringRequest(RUN));
        clock.now = at("09:59:10");
        monitor.step();
        assertThat(data.monitoringReadiness(RUN)).doesNotExist();
    }
}
