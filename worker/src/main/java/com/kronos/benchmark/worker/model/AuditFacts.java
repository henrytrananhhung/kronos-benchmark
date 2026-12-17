package com.kronos.benchmark.worker.model;

import com.kronos.benchmark.core.model.evidence.AuditAccount;
import com.kronos.benchmark.core.model.evidence.AuditCharge;
import com.kronos.benchmark.core.model.evidence.AuditOperation;
import com.kronos.benchmark.core.model.evidence.AuditReservation;
import com.kronos.benchmark.core.model.evidence.AuditStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * What the application reports about a batch. Empty lists when it did not settle.
 *
 * @param clockDifference  how far the application's clock is ahead of ours
 * @param clockUncertainty by how much that measurement can be wrong at most
 * @param settlement       elapsed time from the end of the load until the application had finished, or null when it did not
 */
public record AuditFacts(
        AuditStatus status,
        Duration clockDifference,
        Duration clockUncertainty,
        Duration settlement,
        List<AuditReservation> reservations,
        List<AuditCharge> charges,
        List<AuditAccount> accounts,
        List<AuditOperation> operations) {

    public AuditFacts {
        reservations = List.copyOf(reservations);
        charges = List.copyOf(charges);
        accounts = List.copyOf(accounts);
        operations = List.copyOf(operations);
    }

    /** A time of the application on our clock. */
    public long toOurClock(Instant theirs) {
        return theirs.minus(clockDifference).toEpochMilli();
    }
}
