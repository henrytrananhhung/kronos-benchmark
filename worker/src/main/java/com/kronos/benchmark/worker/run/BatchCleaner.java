package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.evidence.AuditStatus;
import com.kronos.benchmark.core.model.evidence.CleanupResponse;
import com.kronos.benchmark.worker.client.ManagementClient;
import com.kronos.benchmark.worker.result.CleanupResult;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Removes a batch and confirms it with a second question: the audit must show nothing anymore. It is never skipped or
 * cancelled, because leftover data would disturb every later run.
 */
final class BatchCleaner {

    private static final Logger LOG = LoggerFactory.getLogger(BatchCleaner.class);
    private static final Duration LONGEST = Duration.ofSeconds(40);

    private final ManagementClient client;

    BatchCleaner(ManagementClient client) {
        this.client = client;
    }

    CleanupResult clean(String runId, String batchId) {
        Instant deadline = Instant.now().plus(LONGEST);
        try {
            CleanupResponse response = client.cleanUp(runId, batchId);
            while (response.status() != CleanupResponse.Status.CLEAN && Instant.now().isBefore(deadline)) {
                LOG.info("The application is still cleaning up {}", batchId);
                Thread.sleep(1_000);
                response = client.cleanUp(runId, batchId);
            }
            if (response.status() != CleanupResponse.Status.CLEAN) {
                return new CleanupResult(false, "The cleanup did not finish within " + LONGEST.toSeconds() + " s");
            }
            if (!response.remaining().nothing()) {
                return new CleanupResult(false, "The cleanup answered CLEAN, but reports remaining data");
            }
            AuditStatus status = client.auditStatus(runId, batchId);
            if (!status.settled() || status.outstanding() > 0 || !status.totals().allZero()) {
                return new CleanupResult(false, "The cleanup answered CLEAN, but the audit still shows data or work");
            }
            return new CleanupResult(true, "The application confirmed the cleanup, and the audit shows nothing left");
        } catch (KronosException e) {
            return new CleanupResult(false, e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new CleanupResult(false, "Interrupted during the cleanup");
        }
    }
}
