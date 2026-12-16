package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.configuration.Correlation;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.evidence.AuditOperation;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.worker.load.LoadResult;
import com.kronos.benchmark.worker.load.OperationRecord;
import com.kronos.benchmark.worker.model.AuditFacts;
import com.kronos.benchmark.worker.model.SeededBatch;
import com.kronos.benchmark.worker.plan.PlannedOperation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Joins plan, records and the audit's background operations to one list of attempts. */
public final class EvidenceBuilder {

    /** An operation that was due just before the end may start a moment later. */
    private static final long LATE_START_MILLIS = 10;

    private final ParticipantConfiguration configuration;
    private final Workload workload;
    private final SeededBatch batch;

    public EvidenceBuilder(ParticipantConfiguration configuration, Workload workload, SeededBatch batch) {
        this.configuration = configuration;
        this.workload = workload;
        this.batch = batch;
    }

    /**
     * Returns the started operations. An index below the highest recorded one without a record was started too, because
     * k6 gives out indexes in order. Its outcome is unknown.
     *
     * @param audit null when there is none
     */
    public List<Attempt> attempts(List<PlannedOperation> plan, LoadResult load, AuditFacts audit) {
        OperationRecord[] records = new OperationRecord[plan.size()];
        int highest = -1;
        int highestWarmUp = -1;
        for (OperationRecord record : load.records()) {
            if (record.index() >= 0 && record.index() < plan.size() && records[record.index()] == null) {
                records[record.index()] = record;
                highest = Math.max(highest, record.index());
                if (record.index() < workload.warmUpOperations()) {
                    highestWarmUp = Math.max(highestWarmUp, record.index());
                }
            }
        }
        Map<String, AuditOperation> background = background(audit);
        List<Attempt> attempts = new ArrayList<>();
        for (PlannedOperation operation : plan.subList(0, highest + 1)) {
            OperationRecord record = records[operation.index()];
            boolean warmUp = operation.index() < workload.warmUpOperations();
            // In a race, reads and reservations are counted separately.
            boolean started = record != null || !warmUp || operation.index() < highestWarmUp || !workload.isRace();
            if (started) {
                attempts.add(attempt(operation, record, load.measuredStartMillis(), background, audit));
            }
        }
        return attempts;
    }

    /** How many records repeat an index or do not belong to the plan. */
    public static long invalidIndexes(List<PlannedOperation> plan, LoadResult load) {
        int[] indexes = load.records().stream().mapToInt(OperationRecord::index).toArray();
        long distinct = Arrays.stream(indexes).filter(index -> index >= 0 && index < plan.size()).distinct().count();
        return indexes.length - distinct;
    }

    private static Map<String, AuditOperation> background(AuditFacts audit) {
        Map<String, AuditOperation> byId = new HashMap<>();
        if (audit != null) {
            audit.operations().forEach(operation -> byId.putIfAbsent(operation.correlationId(), operation));
        }
        return byId;
    }

    private Attempt attempt(PlannedOperation operation, OperationRecord record, Long measuredStart,
            Map<String, AuditOperation> background, AuditFacts audit) {
        String userId = batch.users().get(operation.user()).userId();
        String spaceId = operation.space() < 0 ? null : batch.spaces().get(operation.space()).key();
        String correlationId = correlationId(operation, record);
        Outcome outcome = record == null ? Outcome.UNKNOWN : record.outcome();
        RejectionReason reason = record == null ? null : record.reason();
        Long finalMillis = record == null || outcome == Outcome.PENDING ? null : record.endedMillis();
        AuditOperation later =
                outcome == Outcome.PENDING && correlationId != null ? background.get(correlationId) : null;
        if (later != null) {
            outcome = switch (later.outcome()) {
                case SUCCESS -> Outcome.SUCCESS;
                case REJECTED -> Outcome.REJECTED;
                case FAILED -> Outcome.TECHNICAL_ERROR;
            };
            reason = outcome == Outcome.REJECTED ? toReason(later.reason()) : null;
            finalMillis = later.completedAt().minus(audit.clockDifference()).toEpochMilli();
        }
        return new Attempt(operation, record, userId, spaceId, correlationId, outcome, reason, finalMillis,
                isMeasured(operation, record, measuredStart));
    }

    private String correlationId(PlannedOperation operation, OperationRecord record) {
        Correlation correlation = configuration.operations().get(operation.type()).correlation();
        if (correlation == null) {
            return null;
        }
        if (correlation.from() == Correlation.Source.REQUEST) {
            return operation.uuid().toString();
        }
        return record == null ? null : record.correlationId();
    }

    /**
     * By real send time, because dropped arrivals move later operations forward. k6 runs a second longer than measured,
     * so after drops some operations follow the measured part. They are verified, but they are no delivered load.
     */
    private boolean isMeasured(PlannedOperation operation, OperationRecord record, Long measuredStart) {
        if (workload.isRace() || record == null || measuredStart == null) {
            return operation.index() >= workload.warmUpOperations();
        }
        long sinceStart = record.sentMillis() - measuredStart;
        return sinceStart >= 0 && sinceStart < workload.durationSeconds() * 1_000L + LATE_START_MILLIS;
    }

    private static RejectionReason toReason(String text) {
        for (RejectionReason reason : RejectionReason.values()) {
            if (reason.name().equals(text)) {
                return reason;
            }
        }
        return RejectionReason.OTHER;
    }
}
