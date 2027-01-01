package com.kronos.benchmark.portal.service.run;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.portal.exception.PortalException;
import com.kronos.benchmark.portal.model.run.ArchivedEvidence;
import com.kronos.benchmark.portal.repository.RawEvidenceRepository;
import com.kronos.benchmark.portal.repository.RunRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Sees to it that the raw files of a run are on the disk before somebody downloads its evidence (decision 120). The portal
 * only asks: the VM brings them back from Cloud Storage, and never while a benchmark sends load.
 */
@Service
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class RawEvidenceService {

    /** A measured load takes at most about 3 minutes. The load balancer ends a request after 5. */
    private static final Duration PATIENCE = Duration.ofMinutes(4);
    private static final Duration PAUSE = Duration.ofMillis(200);
    /** Files that the VM may remove sooner than this are asked for, so that none disappears during a download. */
    private static final Duration DOWNLOAD = Duration.ofHours(1);

    private final RawEvidenceRepository raw;
    private final RunRepository runs;
    private final Clock clock;
    private final Duration patience;
    /** How many people wait for the files of a run. They share one request, and the last one takes it back. */
    private final Map<String, Integer> waiting = new ConcurrentHashMap<>();

    @Autowired
    RawEvidenceService(RawEvidenceRepository raw, RunRepository runs, Clock clock) {
        this(raw, runs, clock, PATIENCE);
    }

    /**
     * Returns when the files are on the disk, and also when the report was deleted meanwhile: the caller checks again what
     * the person may read.
     */
    public void bringBack(String runId) {
        if (isReady(runId)) {
            return;
        }
        Instant start = clock.instant();
        waiting.compute(runId, (id, others) -> {
            raw.ask(id, start);
            return others == null ? 1 : others + 1;
        });
        try {
            waitForVm(runId, start);
        } finally {
            waiting.computeIfPresent(runId, (id, people) -> {
                if (people > 1) {
                    return people - 1;
                }
                raw.takeBack(id);
                return null;
            });
        }
    }

    private void waitForVm(String runId, Instant start) {
        while (!isReady(runId) && runs.result(runId).isPresent()) {
            Optional<ArchivedEvidence> failed = raw.find(runId)
                    .filter(note -> note.problem() != null && !note.problemAt().isBefore(start));
            if (failed.isPresent()) {
                throw unavailable(failed.get().problem());
            }
            if (!clock.instant().isBefore(start.plus(patience))) {
                throw unavailable("They did not come back in time. While a benchmark sends load, they have to wait.");
            }
            askAgain(runId);
            pause();
        }
    }

    /** The VM deletes a request when it is done with it. It may have answered somebody who asked a moment earlier. */
    private void askAgain(String runId) {
        waiting.computeIfPresent(runId, (id, people) -> {
            if (!raw.isAsked(id)) {
                raw.ask(id, clock.instant());
            }
            return people;
        });
    }

    private boolean isReady(String runId) {
        return raw.find(runId).map(note -> raw.isOnDisk(runId, note) && (note.keptUntil() == null
                || note.keptUntil().isAfter(clock.instant().plus(DOWNLOAD)))).orElse(true);
    }

    private static void pause() {
        try {
            Thread.sleep(PAUSE);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KronosException("Interrupted while waiting for the raw evidence", e);
        }
    }

    private static PortalException unavailable(String why) {
        return PortalException.unavailable("EVIDENCE_NOT_READY",
                "The raw files of this run are in Cloud Storage. " + why + " Try again in a few minutes.");
    }
}
