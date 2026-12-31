package com.kronos.benchmark.worker.watch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.monitoring.MissingReason;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.MonitoringTarget;
import com.kronos.benchmark.core.model.monitoring.Readiness;
import com.kronos.benchmark.core.model.monitoring.ResourceAccess;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import com.kronos.benchmark.core.model.monitoring.TargetState;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.worker.exception.CancelledException;
import com.kronos.benchmark.worker.model.Cancellation;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReadinessGateTest {

    private static final String RUN = "20261223-100000-abcdef";
    private static final Instant NOW = Instant.parse("2026-12-23T10:00:00Z");
    private static final MonitoredResource SERVICE =
            new MonitoredResource(ResourceType.CLOUD_RUN, "secret-service-name", "asia-southeast1");

    @TempDir
    private Path root;
    private DataLayout data;
    private ReadinessGate gate;
    private final Cancellation stop = new Cancellation();

    @BeforeEach
    void start() {
        data = new DataLayout(root);
        gate = new ReadinessGate(data, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ZERO, Duration.ofMillis(1));
    }

    private void request(String token, boolean required) {
        JsonFiles.write(data.monitoringRequest(RUN), new MonitoringRequest("1", RUN, token, TargetState.INCLUDED,
                new MonitoringTarget("parking-project-1", List.of(SERVICE)), null, required));
    }

    private void readiness(String token, Instant at, boolean ready, MissingReason metrics) {
        JsonFiles.write(data.monitoringReadiness(RUN), new Readiness(RUN, token, at, ready,
                List.of(new ResourceAccess(SERVICE, null, metrics)), null));
    }

    @Test
    @DisplayName("a fresh confirmation for the current token lets the run start")
    void ready() {
        request("a", true);
        readiness("a", NOW.minusSeconds(110), true, null);
        assertThatCode(() -> gate.await(RUN, stop, () -> false)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("an old answer, an answer for another token, a missing one or a missing request never start the run")
    void notConfirmed() {
        request("a", true);
        readiness("a", NOW.minusSeconds(121), true, null);
        assertThatThrownBy(() -> gate.await(RUN, stop, () -> false)).isInstanceOf(KronosException.class)
                .hasMessageContaining("MONITORING_NOT_READY").hasMessageContaining("older than 2 minutes")
                .hasMessageContaining("Nothing was sent");

        readiness("b", NOW, true, null);
        assertThatThrownBy(() -> gate.await(RUN, stop, () -> false)).hasMessageContaining("has not answered");

        request("a", false);
        assertThatThrownBy(() -> gate.await(RUN, stop, () -> false)).hasMessageContaining("not asked the monitor");
    }

    @Test
    @DisplayName("what cannot be read is named by its kind and reason, never by its name")
    void reasons() {
        request("a", true);
        readiness("a", NOW, false, MissingReason.NO_PERMISSION);
        assertThatThrownBy(() -> gate.await(RUN, stop, () -> false))
                .hasMessageContaining("Cloud Run service: measurements NO_PERMISSION")
                .hasMessageNotContaining("secret-service-name");

        JsonFiles.write(data.monitoringReadiness(RUN), new Readiness(RUN, "a", NOW, false, List.of(
                new ResourceAccess(SERVICE, null, MissingReason.ERROR), new ResourceAccess(new MonitoredResource(
                        ResourceType.REDIS, "cache", "asia-southeast1"), MissingReason.NO_PERMISSION, null)), null));
        assertThatThrownBy(() -> gate.await(RUN, stop, () -> false)).as("an optional kind is no reason")
                .hasMessageContaining("Cloud Run service: measurements ERROR").hasMessageNotContaining("Redis");
    }

    @Test
    @DisplayName("a cancelled run stops waiting at once")
    void cancelled() {
        gate = new ReadinessGate(data, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofMinutes(3), Duration.ofMillis(1));
        assertThatThrownBy(() -> gate.await(RUN, stop, () -> true)).isInstanceOf(CancelledException.class);
    }

    @Test
    @DisplayName("it waits for the monitor's answer while there is time")
    void waits() {
        request("a", true);
        Clock clock = Clock.systemUTC();
        gate = new ReadinessGate(data, clock, Duration.ofSeconds(20), Duration.ofMillis(20));
        CompletableFuture<Void> waiting = CompletableFuture.runAsync(() -> gate.await(RUN, stop, () -> false));

        await().during(Duration.ofMillis(200)).until(() -> !waiting.isDone());
        readiness("a", clock.instant(), true, null);

        await().until(waiting::isDone);
        assertThat(waiting).isCompleted();
    }

    @Test
    @DisplayName("between executions only a ready reading after the previous load counts, and the run goes on without one")
    void betweenExecutions() {
        Instant loadEnd = NOW.minusSeconds(30);
        request("a", true);
        readiness("a", loadEnd.minusSeconds(1), true, null);
        assertThat(gate.awaitConfiguration(RUN, loadEnd, stop)).as("read during the load").isFalse();
        readiness("a", loadEnd, false, MissingReason.ERROR);
        assertThat(gate.awaitConfiguration(RUN, loadEnd, stop)).as("not everything read").isFalse();
        readiness("b", NOW, true, null);
        assertThat(gate.awaitConfiguration(RUN, loadEnd, stop)).as("another token").isFalse();
        readiness("a", loadEnd, true, null);
        assertThat(gate.awaitConfiguration(RUN, loadEnd, stop)).isTrue();
    }

    @Test
    @DisplayName("between executions a cancelled run stops waiting without an exception")
    void cancelledBetweenExecutions() {
        gate = new ReadinessGate(data, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofMinutes(3), Duration.ofMillis(1));
        request("a", true);
        stop.request();
        assertThat(gate.awaitConfiguration(RUN, NOW, stop)).isFalse();
    }
}
