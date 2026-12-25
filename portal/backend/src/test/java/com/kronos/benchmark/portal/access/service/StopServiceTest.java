package com.kronos.benchmark.portal.access.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.access.model.StopAnswer;
import com.kronos.benchmark.portal.access.repository.TestRepositories;
import com.kronos.benchmark.portal.common.config.PortalProperties.AuthMode;
import com.kronos.benchmark.portal.common.exception.PortalException;
import com.kronos.benchmark.portal.common.model.AuditEntry;
import com.kronos.benchmark.portal.common.repository.AuditRepository;
import com.kronos.benchmark.portal.common.repository.TestAudit;
import com.kronos.benchmark.portal.common.security.CurrentUser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The two files between portal and VM. SharedPortalTest has the endpoint and its rights. */
class StopServiceTest {

    private static final CurrentUser ADMIN = new CurrentUser("admin@example.com", true);
    private static final Duration PATIENCE = Duration.ofMillis(600);

    @TempDir
    private Path directory;
    private DataLayout data;
    private AuditRepository audit;
    private StopService service;

    @BeforeEach
    void open() {
        data = new DataLayout(directory);
        audit = TestAudit.in(data);
        service = new StopService(AuthMode.IAP, TestRepositories.stops(data), audit, Clock.systemUTC(), PATIENCE);
    }

    /** The VM: takes the request as soon as it is there, and answers after this time. */
    private void vm(Duration later, StopAnswer answer) {
        CompletableFuture.runAsync(() -> {
            await().pollDelay(Duration.ZERO).pollInterval(Duration.ofMillis(10))
                    .until(() -> Files.deleteIfExists(data.stopRequest()));
            await().pollDelay(later).until(() -> true);
            JsonFiles.write(data.stopAnswer(), answer);
        });
    }

    private List<AuditEntry> audited() {
        return audit.read(YearMonth.now(ZoneOffset.UTC));
    }

    @Test
    @DisplayName("a request that the VM does not take is taken back, so that nothing stops Kronos later")
    void noAnswer() {
        StopAnswer answer = service.stop(ADMIN);

        assertThat(answer.stopping()).isFalse();
        assertThat(answer.reasons()).singleElement().asString().contains("did not answer", "taken back");
        assertThat(data.stopRequest()).doesNotExist();
        assertThat(audited()).extracting(AuditEntry::action).containsExactly("STOP_REQUESTED", "STOP_REFUSED");
    }

    @Test
    @DisplayName("a request that the VM took is not taken back: its late answer still counts")
    void lateAnswer() {
        vm(PATIENCE.plusMillis(200), new StopAnswer(true, List.of()));

        assertThat(service.stop(ADMIN).stopping()).isTrue();
        assertThat(audited()).extracting(AuditEntry::action).containsExactly("STOP_REQUESTED");
    }

    @Test
    @DisplayName("a VM that takes the request and never answers is reported as such, not as a stop")
    void takenWithoutAnswer() {
        CompletableFuture.runAsync(() -> await().pollInterval(Duration.ofMillis(10))
                .until(() -> Files.deleteIfExists(data.stopRequest())));

        StopAnswer answer = service.stop(ADMIN);

        assertThat(answer.stopping()).isFalse();
        assertThat(answer.reasons()).singleElement().asString().contains("has taken the request but does not answer");
    }

    @Test
    @DisplayName("the answer to an earlier request is never taken for the answer to a new one")
    void olderAnswer() {
        JsonFiles.write(data.stopAnswer(), new StopAnswer(true, List.of()));
        vm(Duration.ofMillis(100), StopAnswer.refused("A benchmark is running."));

        assertThat(service.stop(ADMIN)).isEqualTo(StopAnswer.refused("A benchmark is running."));
    }

    @Test
    @DisplayName("two administrators cannot stop Kronos at the same time")
    void oneAtATime() {
        CompletableFuture<StopAnswer> first = CompletableFuture.supplyAsync(() -> service.stop(ADMIN));
        await().pollInterval(Duration.ofMillis(10)).until(() -> Files.exists(data.stopRequest()));

        assertThatThrownBy(() -> service.stop(new CurrentUser("other@example.com", true)))
                .isInstanceOfSatisfying(PortalException.class,
                        refused -> assertThat(refused.code()).isEqualTo("STOP_IN_PROGRESS"));
        assertThat(first.join().stopping()).isFalse();
        assertThat(audited()).extracting(AuditEntry::actor).containsOnly(ADMIN.email());
    }
}
