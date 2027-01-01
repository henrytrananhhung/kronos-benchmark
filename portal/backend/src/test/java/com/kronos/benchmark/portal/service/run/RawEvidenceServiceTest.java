package com.kronos.benchmark.portal.service.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.exception.PortalException;
import com.kronos.benchmark.portal.repository.TestRepositories;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The files between portal and VM. SharedPortalTest has the endpoint and its rights, kronosctl-evidence.test.sh the VM. */
class RawEvidenceServiceTest {

    private static final String RUN = "20270101-100000-aaaaaa";
    private static final String RECORDS = "executions/race/records.txt";
    private static final String AUDIT = "executions/race/audit.json";
    private static final Duration PATIENCE = Duration.ofMillis(1200);

    @TempDir
    private Path directory;
    private DataLayout data;
    private RawEvidenceService service;

    @BeforeEach
    void open() {
        data = new DataLayout(directory);
        service = new RawEvidenceService(TestRepositories.rawEvidence(data), TestRepositories.runs(data),
                Clock.systemUTC(), PATIENCE);
        JsonFiles.writeText(data.result(RUN), "{}");
        JsonFiles.writeText(data.run(RUN).resolve(RECORDS), "records");
        JsonFiles.writeText(data.run(RUN).resolve(AUDIT), "{}");
    }

    /** The note as the VM writes it, with the fields that only the VM needs. */
    private void note(Instant keptUntil, String problem, Instant problemAt) {
        Map<String, Object> note = new HashMap<>();
        note.put("generation", "1");
        note.put("files", List.of(Map.of("path", RECORDS, "size", 7, "sha256", "ab"),
                Map.of("path", AUDIT, "size", 2, "sha256", "cd")));
        note.put("keptUntil", keptUntil);
        note.put("problem", problem);
        note.put("problemAt", problemAt);
        // Windows cannot replace a file that somebody waiting is reading at this moment. The VM runs on Linux, which can.
        await().pollDelay(Duration.ZERO).pollInterval(Duration.ofMillis(5)).ignoreExceptions().until(() -> {
            JsonFiles.write(data.archivedEvidence(RUN), note);
            return true;
        });
    }

    private void moved() throws IOException {
        note(Instant.now().minusSeconds(60), null, null);
        Files.delete(data.run(RUN).resolve(RECORDS));
        Files.delete(data.run(RUN).resolve(AUDIT));
    }

    private void placeFiles() {
        note(Instant.now().plus(Duration.ofDays(1)), null, null);
        JsonFiles.writeText(data.run(RUN).resolve(RECORDS), "records");
        JsonFiles.writeText(data.run(RUN).resolve(AUDIT), "{}");
    }

    private void awaitRequest() {
        await().pollDelay(Duration.ZERO).pollInterval(Duration.ofMillis(5))
                .until(() -> Files.exists(data.evidenceRequest(RUN)));
    }

    private CompletableFuture<Void> download() {
        return CompletableFuture.runAsync(() -> service.bringBack(RUN));
    }

    private void assertNothingIsAsked() {
        service.bringBack(RUN);
        assertThat(data.evidenceRequest(RUN).getParent()).as("the folder of the requests").doesNotExist();
    }

    @Test
    @DisplayName("a run without a note, as on every single computer, asks nobody and writes nothing")
    void neverCopied() {
        assertNothingIsAsked();
        assertThat(directory.resolve("evidence")).doesNotExist();
    }

    @Test
    @DisplayName("files that are on the disk are used at once, when they stay there long enough for a download")
    void onDisk() {
        note(null, null, null);
        assertNothingIsAsked();
        note(Instant.now().plus(Duration.ofMinutes(61)), null, null);
        assertNothingIsAsked();
    }

    @Test
    @DisplayName("files that the VM may remove within the hour are asked for, although they are still there")
    void soonRemoved() {
        note(Instant.now().plus(Duration.ofMinutes(59)), null, null);
        CompletableFuture<Void> download = download();
        awaitRequest();
        note(Instant.now().plus(Duration.ofDays(1)), null, null);

        download.join();
        assertThat(data.evidenceRequest(RUN)).doesNotExist();
    }

    @Test
    @DisplayName("moved files are waited for until every one of them is back, and the request is gone afterwards")
    void comeBack() throws IOException {
        moved();
        CompletableFuture<Void> download = download();
        awaitRequest();
        note(Instant.now().plus(Duration.ofDays(1)), null, null);
        JsonFiles.writeText(data.run(RUN).resolve(RECORDS), "records");
        await().during(Duration.ofMillis(300)).until(() -> !download.isDone());
        JsonFiles.writeText(data.run(RUN).resolve(AUDIT), "{}");

        download.join();
        assertThat(data.evidenceRequest(RUN)).doesNotExist();
    }

    @Test
    @DisplayName("without an answer of the VM the download is refused, and the request is taken back")
    void noAnswer() throws IOException {
        moved();
        assertThatThrownBy(() -> service.bringBack(RUN)).isInstanceOfSatisfying(PortalException.class, refused -> {
            assertThat(refused.status().value()).isEqualTo(503);
            assertThat(refused.code()).isEqualTo("EVIDENCE_NOT_READY");
            assertThat(refused).hasMessageContaining("did not come back in time");
        });
        assertThat(data.evidenceRequest(RUN)).doesNotExist();
    }

    @Test
    @DisplayName("a failure is reported at once with its reason, but never the failure of an earlier attempt")
    void failure() throws IOException {
        moved();
        note(Instant.now().minusSeconds(60), "An earlier failure.", Instant.now().minusSeconds(30));
        CompletableFuture<Void> download = download();
        awaitRequest();
        await().during(Duration.ofMillis(300)).until(() -> !download.isDone());
        note(Instant.now().minusSeconds(60), "The copy is damaged.", Instant.now());

        assertThatThrownBy(download::join).isInstanceOf(CompletionException.class)
                .hasCauseInstanceOf(PortalException.class).hasMessageContaining("The copy is damaged.");
    }

    @Test
    @DisplayName("somebody who gives up does not take the request away from somebody who still waits")
    void oneGivesUp() throws IOException {
        moved();
        CompletableFuture<Void> first = download();
        awaitRequest();
        await().pollDelay(PATIENCE.dividedBy(2)).until(() -> true);
        CompletableFuture<Void> second = download();

        assertThatThrownBy(first::join).hasMessageContaining("did not come back in time");
        assertThat(data.evidenceRequest(RUN)).as("the request of the second person").exists();
        assertThat(second).isNotDone();
        placeFiles();

        second.join();
        assertThat(data.evidenceRequest(RUN)).doesNotExist();
    }

    @Test
    @DisplayName("many people at once share one request, all get the files, and nothing is left")
    void together() throws IOException {
        moved();
        List<CompletableFuture<Void>> downloads = List.of(download(), download(), download());
        awaitRequest();
        placeFiles();

        assertThatCode(() -> downloads.forEach(CompletableFuture::join)).doesNotThrowAnyException();
        assertThat(data.evidenceRequest(RUN)).doesNotExist();
        assertThat(data.evidenceRequest(RUN).getParent()).isEmptyDirectory();
    }

    @Test
    @DisplayName("when the VM deletes the request with its answer to somebody else, it is asked again")
    void askedAgain() throws IOException {
        moved();
        CompletableFuture<Void> download = download();
        awaitRequest();
        Files.delete(data.evidenceRequest(RUN));
        awaitRequest();
        placeFiles();
        download.join();
    }

    @Test
    @DisplayName("nobody goes on waiting for a report that is deleted meanwhile")
    void deletedMeanwhile() throws IOException {
        moved();
        CompletableFuture<Void> download = download();
        awaitRequest();
        Files.delete(data.result(RUN));

        download.join();
        assertThat(data.evidenceRequest(RUN)).doesNotExist();
    }
}
