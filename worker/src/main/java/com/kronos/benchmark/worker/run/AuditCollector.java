package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.model.evidence.AuditAccount;
import com.kronos.benchmark.core.model.evidence.AuditCharge;
import com.kronos.benchmark.core.model.evidence.AuditOperation;
import com.kronos.benchmark.core.model.evidence.AuditReservation;
import com.kronos.benchmark.core.model.evidence.AuditSection;
import com.kronos.benchmark.core.model.evidence.AuditStatus.ChargeEvidence;
import com.kronos.benchmark.core.model.evidence.AuditStatus;
import com.kronos.benchmark.worker.client.ManagementClient;
import com.kronos.benchmark.worker.client.ManagementClient.TimedStatus;
import com.kronos.benchmark.worker.model.AuditFacts;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Waits until the application has finished its work, then reads all facts. */
final class AuditCollector {

    private static final Logger LOG = LoggerFactory.getLogger(AuditCollector.class);

    /** How often a status that contradicts itself is asked again. */
    private static final int CONTRADICTIONS = 5;

    private final ManagementClient client;
    private final Cancellation cancellation;

    AuditCollector(ManagementClient client, Cancellation cancellation) {
        this.client = client;
        this.cancellation = cancellation;
    }

    /**
     * Waits at most as long as allowed. Waiting is measured as elapsed time, so a change of the computer's clock cannot
     * shorten or extend it. Call it as soon as the load has ended.
     */
    AuditFacts collect(String runId, String batchId, Duration settlementTimeout) {
        long start = System.nanoTime();
        TimedStatus latest = client.timedAuditStatus(runId, batchId);
        // The shortest call says most exactly how the two clocks differ.
        TimedStatus shortest = latest;
        int contradictions = 0;
        while (!isFinished(latest.status()) && elapsed(start).compareTo(settlementTimeout) < 0
                && contradictions < CONTRADICTIONS) {
            LOG.info("The application is still working on {} operations", latest.status().outstanding());
            cancellation.pause(Duration.ofSeconds(1));
            latest = client.timedAuditStatus(runId, batchId);
            shortest = latest.roundTrip().compareTo(shortest.roundTrip()) < 0 ? latest : shortest;
            contradictions += latest.status().settled() && !isFinished(latest.status()) ? 1 : 0;
        }
        Duration uncertainty = shortest.roundTrip().dividedBy(2);
        // Positive when the application's clock is ahead.
        Duration clockDifference =
                Duration.between(shortest.sentAt().plus(uncertainty), shortest.status().serverTime());
        AuditStatus status = latest.status();
        Duration settlement = isFinished(status) ? elapsed(start) : null;
        if (!status.settled()) {
            return new AuditFacts(status, clockDifference, uncertainty, settlement,
                    List.of(), List.of(), List.of(), List.of());
        }
        cancellation.check();
        return new AuditFacts(status, clockDifference, uncertainty, settlement,
                client.auditSection(runId, batchId, AuditSection.RESERVATIONS, AuditReservation.class),
                status.evidence().charges() == ChargeEvidence.TRANSACTIONS
                        ? client.auditSection(runId, batchId, AuditSection.CHARGES, AuditCharge.class)
                        : List.of(),
                client.auditSection(runId, batchId, AuditSection.ACCOUNTS, AuditAccount.class),
                client.auditSection(runId, batchId, AuditSection.OPERATIONS, AuditOperation.class));
    }

    /** "Settled" together with open operations is a contradiction, not the end of the work. */
    private static boolean isFinished(AuditStatus status) {
        return status.settled() && status.outstanding() == 0;
    }

    private static Duration elapsed(long start) {
        return Duration.ofNanos(System.nanoTime() - start);
    }
}
