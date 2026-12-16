package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.model.evidence.AuditAccount;
import com.kronos.benchmark.core.model.evidence.AuditCharge;
import com.kronos.benchmark.core.model.evidence.AuditOperation;
import com.kronos.benchmark.core.model.evidence.AuditReservation;
import com.kronos.benchmark.core.model.evidence.AuditSection;
import com.kronos.benchmark.core.model.evidence.AuditStatus.ChargeEvidence;
import com.kronos.benchmark.core.model.evidence.AuditStatus;
import com.kronos.benchmark.worker.client.ManagementClient;
import com.kronos.benchmark.worker.model.AuditFacts;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Waits until the application has finished its work, then reads all facts. */
final class AuditCollector {

    private static final Logger LOG = LoggerFactory.getLogger(AuditCollector.class);

    private final ManagementClient client;
    private final Cancellation cancellation;

    AuditCollector(ManagementClient client, Cancellation cancellation) {
        this.client = client;
        this.cancellation = cancellation;
    }

    AuditFacts collect(String runId, String batchId, Duration settlementTimeout) {
        Instant deadline = Instant.now().plus(settlementTimeout);
        Instant before = Instant.now();
        AuditStatus status = client.auditStatus(runId, batchId);
        Instant after = Instant.now();
        // Positive when the application's clock is ahead.
        Duration clockDifference = Duration.between(before.plus(Duration.between(before, after).dividedBy(2)),
                status.serverTime());
        while (!status.settled() && Instant.now().isBefore(deadline)) {
            LOG.info("The application is still working on {} operations", status.outstanding());
            cancellation.pause(Duration.ofSeconds(1));
            status = client.auditStatus(runId, batchId);
        }
        if (!status.settled()) {
            return new AuditFacts(status, clockDifference, List.of(), List.of(), List.of(), List.of());
        }
        cancellation.check();
        return new AuditFacts(status, clockDifference,
                client.auditSection(runId, batchId, AuditSection.RESERVATIONS, AuditReservation.class),
                status.evidence().charges() == ChargeEvidence.TRANSACTIONS
                        ? client.auditSection(runId, batchId, AuditSection.CHARGES, AuditCharge.class)
                        : List.of(),
                client.auditSection(runId, batchId, AuditSection.ACCOUNTS, AuditAccount.class),
                client.auditSection(runId, batchId, AuditSection.OPERATIONS, AuditOperation.class));
    }
}
