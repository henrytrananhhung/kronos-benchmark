package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.evidence.AuditSection;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.worker.load.LoadResult;
import com.kronos.benchmark.worker.model.AuditFacts;
import com.kronos.benchmark.worker.model.BoardState;
import com.kronos.benchmark.worker.model.Limits;
import com.kronos.benchmark.worker.model.SeededBatch;
import java.util.List;
import java.util.stream.Stream;

/**
 * Everything the rules may look at.
 *
 * @param attempts     started operations, including warm-up and those without a record
 * @param audit        null when the audit could not be read
 * @param auditProblem why the audit is missing, or null
 * @param board        board after the load, or null when it could not be read
 * @param boardProblem why the board is missing, or null
 */
public record Evidence(
        Workload workload,
        Limits limits,
        SeededBatch batch,
        LoadResult load,
        List<Attempt> attempts,
        AuditFacts audit,
        String auditProblem,
        BoardState board,
        String boardProblem) {

    public Evidence {
        attempts = List.copyOf(attempts);
    }

    /** Facts may be used only when the application has finished its work. */
    public boolean hasFacts() {
        return audit != null && audit.status().settled();
    }

    public String missingFacts() {
        return audit == null ? auditProblem : "The application did not finish its work in time, "
                + audit.status().outstanding() + " operations are open";
    }

    /**
     * Whether the audit delivered as many records as it announced. Only then does the absence of a record prove
     * anything.
     */
    public boolean isComplete(AuditSection section) {
        int found = switch (section) {
            case RESERVATIONS -> audit.reservations().size();
            case CHARGES -> audit.charges().size();
            case ACCOUNTS -> audit.accounts().size();
            case OPERATIONS -> audit.operations().size();
        };
        return audit.status().totals().of(section) == found;
    }

    /** How many requests k6 finished, by its own count. Call it only when k6 finished normally. */
    public long finishedRequests() {
        long iterations = load.summary().iterations();
        // An iteration of the race sends a read and a reservation. Under constant load, iterations after the end of the
        // plan send nothing.
        return workload.isRace() ? iterations * 2
                : Math.min(iterations, workload.warmUpOperations() + workload.scheduledOperations());
    }

    /**
     * Whether we know of every request that was sent. If k6 ended early or its last records are lost, the application
     * may have stored something that was requested without our knowledge.
     */
    public boolean knowsAllRequests() {
        return load.summary() != null && attempts.size() >= finishedRequests();
    }

    /**
     * Whether the workload planned none of these operations, on purpose. A planned operation that was not delivered is
     * not excluded: the load rules judge it.
     */
    public boolean excludes(BenchmarkOperation type) {
        return workload.planned().of(type) == 0;
    }

    public Stream<Attempt> of(BenchmarkOperation type) {
        return attempts.stream().filter(attempt -> attempt.operation().type().equals(type));
    }

    public List<Attempt> measured() {
        return attempts.stream().filter(Attempt::measured).toList();
    }
}
