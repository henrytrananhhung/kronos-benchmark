package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.worker.load.OperationRecord;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CheckGroup;
import com.kronos.benchmark.worker.result.Matching;
import com.kronos.benchmark.worker.result.Metrics;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Runs all rules on the evidence of one execution. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Verifier {

    private static final int K6_TIMEOUT = 1050;

    /** What the verification found out. */
    public record Findings(Metrics metrics, Matching.Summary matching, List<Check> checks, List<String> notes) {
    }

    /** @param invalidIndexes see {@link EvidenceBuilder#invalidIndexes} */
    public static Findings verify(Evidence evidence, long invalidIndexes) {
        Metrics metrics = MetricsCalculator.calculate(evidence, ParkingBenchmark.OPERATIONS);
        List<Check> checks = new ArrayList<>();
        checks.addAll(ReservationVerifier.verify(evidence));
        checks.addAll(FinancialVerifier.verify(evidence));
        checks.addAll(ReconciliationVerifier.verify(evidence, invalidIndexes));
        checks.addAll(PerformanceVerifier.verify(evidence, metrics));
        return new Findings(metrics, Matcher.match(evidence), checks, notes(evidence));
    }

    /** A proven violation counts more than missing evidence, and that counts more than a load we did not deliver. */
    public static Verdict verdict(Collection<Check> checks) {
        return Verdict.worstOf(checks.stream().map(check -> switch (check.status()) {
            case FAIL -> Verdict.FAIL;
            case INCOMPLETE -> Verdict.INCOMPLETE;
            case INVALID -> Verdict.INVALID;
            case PASS, NOT_APPLICABLE, NOT_VERIFIED, REPORTED -> Verdict.PASS;
        }).toList());
    }

    /** The verdict of the business rules alone: reservations, money and the audit, without performance. */
    public static Verdict correctness(Collection<Check> checks) {
        return verdict(checks.stream().filter(check -> check.group() == CheckGroup.RESERVATION
                || check.group() == CheckGroup.FINANCIAL || check.group() == CheckGroup.RECONCILIATION).toList());
    }

    /** Explains answers that no rule describes, because that is usually a gap in the configuration. */
    private static List<String> notes(Evidence evidence) {
        Map<String, Integer> strange = new TreeMap<>();
        for (Attempt attempt : evidence.attempts()) {
            OperationRecord record = attempt.record();
            if (record == null) {
                continue;
            }
            String name = attempt.operation().type().id();
            if (record.outcome() == Outcome.TECHNICAL_ERROR) {
                strange.merge(name + ": HTTP " + record.status() + " fits no response rule", 1, Integer::sum);
            } else if (record.outcome() == Outcome.UNKNOWN) {
                strange.merge(name + ": no answer, k6 error " + record.errorCode()
                        + (record.errorCode() == K6_TIMEOUT ? " (timeout)" : ""), 1, Integer::sum);
            }
        }
        List<String> notes = new ArrayList<>();
        Workload workload = evidence.workload();
        if (evidence.excludes(ParkingBenchmark.READ_SPACES) && workload.warmUpOperations() > 0) {
            notes.add("Not measured: " + workload.warmUpOperations() + " reads of the parking spaces opened the "
                    + "connections before the measurement, and the board was read once after the load to compare it "
                    + "with the audit. Reading the spaces is not part of this workload and is not counted or tested");
        }
        strange.forEach((text, count) -> notes.add(text + " (" + count + " times)"));
        return notes;
    }
}
