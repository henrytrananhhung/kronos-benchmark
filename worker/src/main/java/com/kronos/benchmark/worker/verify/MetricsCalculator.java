package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.BenchmarkOperations;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.worker.load.K6Summary;
import com.kronos.benchmark.worker.model.AuditFacts;
import com.kronos.benchmark.worker.result.Completion;
import com.kronos.benchmark.worker.result.Latency;
import com.kronos.benchmark.worker.result.Metrics;
import com.kronos.benchmark.worker.result.Metrics.OperationMetrics;
import com.kronos.benchmark.worker.result.Metrics.Second;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.LongSummaryStatistics;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Calculates all numbers of the report from the single records. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class MetricsCalculator {

    /** Errors that came with an answer, so with an HTTP status. UNKNOWN has none. */
    private static final Set<Outcome> ANSWERED_ERRORS = EnumSet.of(Outcome.CAPACITY_ERROR, Outcome.TECHNICAL_ERROR);

    static Metrics calculate(Evidence evidence, BenchmarkOperations operations) {
        List<Attempt> recorded = evidence.measured().stream().filter(item -> item.record() != null).toList();
        Map<String, OperationMetrics> byOperation = new LinkedHashMap<>();
        for (BenchmarkOperation type : operations.all()) {
            List<Attempt> own = recorded.stream().filter(item -> item.operation().type().equals(type)).toList();
            if (!own.isEmpty()) {
                byOperation.put(type.id(), operationMetrics(own));
            }
        }
        K6Summary summary = evidence.load().summary();
        Workload workload = evidence.workload();
        Long start = evidence.load().measuredStartMillis();
        List<Second> series = start == null ? List.of() : series(workload, recorded, start);
        return new Metrics(
                workload.scheduledOperations(),
                recorded.size(),
                summary == null ? 0 : summary.droppedIterations(),
                summary == null ? evidence.load().records().size() : summary.httpRequests(),
                workload.isRace() ? launchSpread(recorded) : null,
                operationMetrics(recorded),
                byOperation,
                series,
                completion(evidence, operations, recorded, series));
    }

    /** Returns null when every answer was final. */
    private static Completion completion(
            Evidence evidence, BenchmarkOperations operations, List<Attempt> recorded, List<Second> series) {
        List<Attempt> accepted = recorded.stream().filter(Attempt::accepted).toList();
        if (accepted.isEmpty()) {
            return null;
        }
        Map<String, Completion.Part> byOperation = new LinkedHashMap<>();
        for (BenchmarkOperation type : operations.all()) {
            List<Attempt> own = accepted.stream().filter(item -> item.operation().type().equals(type)).toList();
            if (!own.isEmpty()) {
                byOperation.put(type.id(), part(own));
            }
        }
        Workload workload = evidence.workload();
        Long start = evidence.load().measuredStartMillis();
        Long openAtLoadEnd = workload.isRace() || start == null ? null
                : openAt(accepted, start + workload.durationSeconds() * 1_000L);
        boolean allTimes = accepted.stream().noneMatch(item -> item.finalMillis() == null);
        AuditFacts audit = evidence.audit();
        Duration settlement = audit == null ? null : audit.settlement();
        return new Completion(part(accepted), byOperation, openAtLoadEnd,
                allTimes && PerformanceVerifier.judgesPace(workload) ? PerformanceVerifier.growth(series) : null,
                settlement != null, settlement == null ? null : settlement.toMillis(),
                audit == null ? null : audit.clockUncertainty().toMillis());
    }

    private static Completion.Part part(List<Attempt> accepted) {
        List<Attempt> completed = accepted.stream().filter(item -> item.outcome() != Outcome.PENDING).toList();
        double[] times = completed.stream().filter(item -> item.finalMillis() != null)
                .mapToDouble(item -> item.finalMillis() - item.record().sentMillis()).toArray();
        return new Completion.Part(accepted.size(), completed.size(), accepted.size() - completed.size(),
                completed.size() - times.length, Latency.of(times), outcomes(accepted), reasons(accepted));
    }

    private static long openAt(List<Attempt> accepted, long millis) {
        return accepted.stream().filter(item -> item.outcome() == Outcome.PENDING || item.finalMillis() == null
                || item.finalMillis() > millis).count();
    }

    private static Double launchSpread(List<Attempt> recorded) {
        LongSummaryStatistics sent =
                recorded.stream().mapToLong(item -> item.record().sentMillis()).summaryStatistics();
        return sent.getCount() == 0 ? null : (double) (sent.getMax() - sent.getMin());
    }

    private static OperationMetrics operationMetrics(List<Attempt> attempts) {
        return new OperationMetrics(attempts.size(), outcomes(attempts), reasons(attempts), latency(attempts),
                errorStatuses(attempts));
    }

    /**
     * The HTTP status of each answer that was an error, by kind of error. Only the direct answer counts: work that was
     * accepted and failed later was no error with the status of its acceptance. Returns null without any error.
     */
    private static Map<Outcome, Map<Integer, Long>> errorStatuses(List<Attempt> attempts) {
        if (attempts.stream().noneMatch(attempt -> ANSWERED_ERRORS.contains(attempt.outcome()))) {
            return null;
        }
        Map<Outcome, Map<Integer, Long>> statuses = new EnumMap<>(Outcome.class);
        attempts.stream().map(Attempt::record).filter(record -> ANSWERED_ERRORS.contains(record.outcome()))
                .forEach(record -> statuses.computeIfAbsent(record.outcome(), outcome -> new TreeMap<>())
                        .merge(record.status(), 1L, Long::sum));
        return statuses;
    }

    private static Map<Outcome, Long> outcomes(List<Attempt> attempts) {
        Map<Outcome, Long> outcomes = new EnumMap<>(Outcome.class);
        for (Outcome outcome : Outcome.values()) {
            outcomes.put(outcome, 0L);
        }
        attempts.forEach(attempt -> outcomes.merge(attempt.outcome(), 1L, Long::sum));
        return outcomes;
    }

    private static Map<String, Long> reasons(List<Attempt> attempts) {
        Map<String, Long> reasons = new TreeMap<>();
        attempts.stream().filter(attempt -> attempt.reason() != null)
                .forEach(attempt -> reasons.merge(attempt.reason().name(), 1L, Long::sum));
        return reasons;
    }

    private static Latency latency(List<Attempt> attempts) {
        return Latency.of(attempts.stream().mapToDouble(item -> item.record().durationMillis()).toArray());
    }

    private static List<Second> series(Workload workload, List<Attempt> recorded, long start) {
        int seconds = workload.isRace() ? raceSeconds(recorded, start) : workload.durationSeconds();
        List<List<Attempt>> bySendTime = new ArrayList<>();
        for (int i = 0; i < seconds; i++) {
            bySendTime.add(new ArrayList<>());
        }
        long[] completed = new long[seconds];
        for (Attempt attempt : recorded) {
            bySendTime.get(second(attempt.record().sentMillis(), start, seconds)).add(attempt);
            if (attempt.finalMillis() != null && attempt.finalMillis() < start + seconds * 1_000L) {
                completed[second(attempt.finalMillis(), start, seconds)]++;
            }
        }
        List<Second> series = new ArrayList<>();
        long outstanding = 0;
        for (int i = 0; i < seconds; i++) {
            List<Attempt> own = bySendTime.get(i);
            Latency latency = latency(own);
            outstanding += own.size() - completed[i];
            series.add(new Second(i, scheduled(workload, i), own.size(), completed[i], outstanding, errors(own),
                    latency.p50(), latency.p95(), latency.p99()));
        }
        return series;
    }

    private static long scheduled(Workload workload, int second) {
        if (workload.isRace()) {
            return second == 0 ? workload.users() : 0;
        }
        return workload.ratePerSecond();
    }

    private static long errors(List<Attempt> attempts) {
        return attempts.stream()
                .filter(item -> item.outcome() == Outcome.CAPACITY_ERROR
                        || item.outcome() == Outcome.TECHNICAL_ERROR
                        || item.outcome() == Outcome.UNKNOWN)
                .count();
    }

    /** A race lasts until its last answer. */
    private static int raceSeconds(List<Attempt> recorded, long start) {
        long last = recorded.stream().mapToLong(item -> item.record().endedMillis()).max().orElse(start);
        return (int) Math.max(1, (last - start) / 1_000 + 1);
    }

    /** Operations just outside the window count for its first or last second. */
    private static int second(long millis, long start, int seconds) {
        return (int) Math.max(0, Math.min((millis - start) / 1_000, seconds - 1));
    }
}
