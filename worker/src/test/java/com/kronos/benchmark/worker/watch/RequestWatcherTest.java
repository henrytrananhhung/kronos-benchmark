package com.kronos.benchmark.worker.watch;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.model.run.OperationMix;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunIds;
import com.kronos.benchmark.core.model.run.RunOptions;
import com.kronos.benchmark.core.model.run.RunRequest;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.model.run.StoredKey;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.core.validator.ContractSchema;
import com.kronos.benchmark.worker.TestData;
import com.kronos.benchmark.worker.config.WorkerEnvironment;
import com.kronos.benchmark.worker.lock.WorkerLock;
import com.kronos.benchmark.worker.run.Cancellation;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** What happens to requests that cannot start. Starting one needs k6 and Linux, so that is tested with the containers. */
class RequestWatcherTest {

    @TempDir
    private Path directory;

    private final Cancellation stop = new Cancellation();
    private final String runId = RunIds.create(Instant.now());
    private DataLayout data;
    private RequestWatcher watcher;
    private Pulse pulse;

    @BeforeEach
    void start() {
        data = new DataLayout(directory.resolve("data"));
        watcher = new RequestWatcher(
                new WorkerEnvironment(data, directory.resolve("secrets"), directory, directory, TestData.LOCAL_TARGETS), stop);
        pulse = new Pulse(data, new RunRequests(data), stop);
    }

    @AfterEach
    void end() {
        pulse.close();
    }

    private static ObjectNode configuration() {
        try (InputStream stream = RequestWatcherTest.class.getResourceAsStream("/kronos/examples/standard-seed.json")) {
            ObjectNode node = (ObjectNode) JsonMappers.standard().readTree(stream);
            ((ObjectNode) node.path("application")).put("baseUrl", "http://127.0.0.1:1");
            return node;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private void request(String id, Instant at, Preset preset, RunOptions options, JsonNode configuration) {
        JsonFiles.write(data.request(runId), new RunRequest("1", id, at, preset, options, configuration));
    }

    private void saveKey(String address) {
        JsonFiles.write(directory.resolve("secrets").resolve("mock-standard.json"), new StoredKey(address, "a-key"));
    }

    private String refused() {
        watcher.handle(runId, pulse);
        RunStatus status = JsonFiles.read(data.status(runId), RunStatus.class);
        assertThat(status.state()).isEqualTo(RunStatus.State.NOT_STARTED);
        assertThat(ContractSchema.RUN_STATUS.validate(JsonFiles.read(data.status(runId), JsonNode.class))).isEmpty();
        assertThat(data.request(runId)).doesNotExist();
        assertThat(data.cancelRequest(runId)).doesNotExist();
        return status.detail();
    }

    @Test
    @DisplayName("an official run on Google Cloud without the monitor's confirmation is not started, and nothing is sent")
    void monitoringNotReady() {
        watcher = new RequestWatcher(new WorkerEnvironment(data, directory.resolve("secrets"), directory, directory,
                TestData.LOCAL_TARGETS), stop, new ReadinessGate(data, java.time.Clock.systemUTC(), Duration.ZERO,
                Duration.ofMillis(1)));
        JsonFiles.write(data.request(runId), new RunRequest("1", runId, Instant.now(), Preset.SUSTAINED,
                RunOptions.DEFAULTS, configuration(), java.util.List.of(), new RunRequest.Evidence(true)));
        saveKey("http://127.0.0.1:1");

        assertThat(refused()).startsWith("MONITORING_NOT_READY").contains("Nothing was sent");
        assertThat(data.runSpec(runId)).doesNotExist();
    }

    @Test
    @DisplayName("without a key nothing starts")
    void noKey() {
        request(runId, Instant.now(), Preset.TRIAL, RunOptions.DEFAULTS, configuration());

        assertThat(refused()).contains("no management key", "My App");
    }

    @Test
    @DisplayName("a key that was entered for another address is not used")
    void otherAddress() {
        request(runId, Instant.now(), Preset.TRIAL, RunOptions.DEFAULTS, configuration());
        saveKey("http://127.0.0.1:2");

        assertThat(refused()).contains("no management key").doesNotContain("a-key");
    }

    @Test
    @DisplayName("a run that was cancelled while waiting never starts")
    void cancelled() throws IOException {
        request(runId, Instant.now(), Preset.TRIAL, RunOptions.DEFAULTS, configuration());
        saveKey("http://127.0.0.1:1");
        Files.createFile(data.cancelRequest(runId));

        assertThat(refused()).isEqualTo("Cancelled before it started");
    }

    @Test
    @DisplayName("an old request does not start after hours without a worker")
    void expired() {
        request(runId, Instant.now().minus(Duration.ofHours(1)), Preset.TRIAL, RunOptions.DEFAULTS, configuration());

        assertThat(refused()).contains("within 10 minutes");
    }

    @Test
    @DisplayName("official presets stay fixed, also for requests")
    void fixedPreset() {
        request(runId, Instant.now(), Preset.RACE, new RunOptions(5, null, null, null, null, null, null, null, null), configuration());
        saveKey("http://127.0.0.1:1");

        assertThat(refused()).contains("official race is fixed");
    }

    @Test
    @DisplayName("broken requests and configurations are refused with the place of the problem")
    void broken() {
        ObjectNode wrong = configuration();
        ((ObjectNode) wrong.at("/operations/reserve/body")).put("spaceId", "{{space.unknown}}");
        request(runId, Instant.now(), Preset.TRIAL, RunOptions.DEFAULTS, wrong);

        assertThat(refused()).contains("/operations/reserve/body", "space.unknown");
    }

    @Test
    @DisplayName("a mix with an operation that the benchmark does not have is refused by its name, also in a file")
    void unknownOperation() {
        OperationMix mix = new OperationMix(Map.of("reserve", 70, "spaces", 20, "deposit", 10, "refund", 0));
        request(runId, Instant.now(), Preset.CUSTOM,
                new RunOptions(null, null, null, null, null, null, Workload.Type.SUSTAINED, null, mix), configuration());
        saveKey("http://127.0.0.1:1");

        assertThat(refused()).contains("no operation \"refund\"");
    }

    @Test
    @DisplayName("a request must belong to its file")
    void otherId() {
        request("20260101-000000-000000", Instant.now(), Preset.TRIAL, RunOptions.DEFAULTS, configuration());

        assertThat(refused()).contains("another run ID");
    }

    @Test
    @DisplayName("a run that had begun before the worker died is not started again")
    void alreadyBegun() throws IOException {
        request(runId, Instant.now(), Preset.TRIAL, RunOptions.DEFAULTS, configuration());
        Files.createDirectories(data.run(runId));
        Files.writeString(data.runSpec(runId), "{}");

        watcher.handle(runId, pulse);

        assertThat(data.request(runId)).doesNotExist();
        assertThat(data.status(runId)).doesNotExist();
    }

    @Test
    @DisplayName("while another worker is busy, the request waits")
    void waits() {
        request(runId, Instant.now(), Preset.TRIAL, RunOptions.DEFAULTS, configuration());
        saveKey("http://127.0.0.1:1");
        try (WorkerLock lock = WorkerLock.acquire(data.state())) {
            watcher.handle(runId, pulse);
            assertThat(lock.isHeld()).isTrue();
        }
        assertThat(data.request(runId)).exists();
        assertThat(data.status(runId)).doesNotExist();
    }

    @Test
    @DisplayName("the worker shows what it is doing, and a cancel file reaches the running benchmark")
    void pulse() throws Exception {
        Cancellation run = new Cancellation();
        pulse.working(runId, run);
        until(() -> Files.exists(data.heartbeat())
                && runId.equals(JsonFiles.read(data.heartbeat(), Heartbeat.class).runId()));
        assertThat(run.isRequested()).isFalse();

        Files.createDirectories(data.requests());
        Files.createFile(data.cancelRequest(runId));

        until(run::isRequested);
        assertThat(stop.isRequested()).isFalse();
    }

    private static void until(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 100 && !condition.getAsBoolean(); i++) {
            Thread.sleep(100);
        }
        assertThat(condition.getAsBoolean()).isTrue();
    }
}
