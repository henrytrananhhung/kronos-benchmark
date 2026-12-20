package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration.Application;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.validator.ContractSchema;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.result.CleanupResult;
import com.kronos.benchmark.worker.result.Conformance;
import com.kronos.benchmark.worker.result.ExecutionResult;
import com.kronos.benchmark.worker.result.RunResult;
import com.kronos.benchmark.worker.state.RunDirectory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Combines the executions to the authoritative result and writes it. */
final class RunResults {

    private static final Logger LOG = LoggerFactory.getLogger(RunResults.class);
    private static final List<String> PROVISIONAL_REASONS = List.of(
            "The loss tolerance is a proposal and not approved yet. It decides only whether Kronos delivered the "
                    + "load; errors of the application are reported against it, not judged",
            "The request timeout is a proposal and not approved yet",
            "The rule for open work and the settlement time are proposals and not approved yet. Growing open work is "
                    + "reported, not judged",
            "The minimum financial evidence is a proposal and not approved yet");
    private static final String RACE_REASON = "There is no approved limit for the time between the first and the last "
            + "request of the race. The measured time is reported, not judged";

    private RunResults() {
    }

    /**
     * @param events      what happened to the run itself, as opposed to one of its executions
     * @param conformance null when it was not reached. It never changes the verdict
     */
    static RunResult combine(
            RunSpec spec, Application application, List<ExecutionResult> executions, boolean cancelled,
            List<String> events, Conformance conformance) {
        List<String> problems = new ArrayList<>(events);
        for (ExecutionResult execution : executions) {
            String name = execution.workload().id() + ": ";
            if (execution.metrics() == null) {
                execution.notes().forEach(note -> problems.add(name + note));
            }
            // Data kept on purpose is reported as the state of the cleanup, not as a problem of the run.
            if (!execution.cleanup().confirmed() && !execution.cleanup().retained()) {
                problems.add(name + "the test data is not removed. " + execution.cleanup().detail());
            }
        }
        if (conformance != null && conformance.cleanup() != null && !conformance.cleanup().confirmed()) {
            problems.add("The test data of the login check is not removed, so new runs of this application are blocked. "
                    + conformance.cleanup().detail());
        }
        List<Verdict> verdicts = new ArrayList<>(executions.stream().map(ExecutionResult::verdict).toList());
        if (executions.size() < spec.workloads().size()) {
            problems.add("Only " + executions.size() + " of " + spec.workloads().size() + " workloads have a result");
            verdicts.add(Verdict.INCOMPLETE);
        }
        return new RunResult("1", spec.benchmark(), spec.runId(), application, spec.preset(), spec.createdAt(),
                Instant.now(), Verdict.worstOf(verdicts), true, provisionalReasons(spec), cancelled, spec.limits(),
                executions, problems, conformance);
    }

    private static List<String> provisionalReasons(RunSpec spec) {
        List<String> reasons = new ArrayList<>(PROVISIONAL_REASONS);
        if (spec.workloads().stream().anyMatch(Workload::isRace)) {
            reasons.add(RACE_REASON);
        }
        return reasons;
    }

    /**
     * Writes the result after checking it against the published schema, and returns what was written. A mistake in the
     * numbers of one execution must not cost the run its result, so these numbers are left out and named as a problem.
     */
    static RunResult publish(RunDirectory files, RunResult result) {
        RunResult valid = problem(result).isPresent() ? withoutImpossibleNumbers(result) : result;
        problem(valid).ifPresent(problem -> {
            throw new KronosException("The result does not fit its own schema at " + problem);
        });
        files.writeResult(valid);
        finishStatus(files, valid);
        return valid;
    }

    private static Optional<String> problem(RunResult result) {
        return ContractSchema.RUN_RESULT.validate(JsonMappers.standard().valueToTree(result)).stream().findFirst()
                .map(issue -> issue.location() + ": " + issue.message());
    }

    private static RunResult withoutImpossibleNumbers(RunResult result) {
        List<ExecutionResult> executions = new ArrayList<>();
        List<String> problems = new ArrayList<>(result.problems());
        for (ExecutionResult execution : result.executions()) {
            Optional<String> problem = problem(with(result, List.of(execution), problems));
            problem.ifPresent(text -> {
                LOG.error("{}: the numbers do not fit the schema at {}", execution.workload().id(), text);
                problems.add(execution.workload().id() + ": the numbers were left out, because they cannot be true. "
                        + text);
            });
            executions.add(problem.isPresent() ? withoutNumbers(execution) : execution);
        }
        return with(result, executions, problems);
    }

    /** The checks stay, so a proven violation stays one. Without numbers, anything else is incomplete. */
    private static ExecutionResult withoutNumbers(ExecutionResult execution) {
        return new ExecutionResult(execution.workload(), execution.planned(), execution.batchId(),
                Verdict.worstOf(List.of(Verdict.INCOMPLETE, execution.verdict())), null, execution.matching(),
                execution.checks(), execution.preparation(), execution.generator(), execution.cleanup(),
                execution.notes(), execution.correctness(), execution.timing());
    }

    private static RunResult with(RunResult result, List<ExecutionResult> executions, List<String> problems) {
        List<Verdict> verdicts = new ArrayList<>(executions.stream().map(ExecutionResult::verdict).toList());
        verdicts.add(result.verdict());
        return new RunResult(result.schemaVersion(), result.benchmark(), result.runId(), result.application(),
                result.preset(), result.startedAt(), result.finishedAt(), Verdict.worstOf(verdicts),
                result.provisional(), result.provisionalReasons(), result.cancelled(), result.limits(), executions,
                problems, result.conformance());
    }

    /**
     * Records the confirmed cleanup of a batch that was kept, in its execution and in a published result. Nothing else
     * changes: the verdict does not depend on the cleanup.
     */
    static void cleanedLater(RunDirectory files, String workloadId, CleanupResult cleanup) {
        files.readExecution(workloadId).filter(execution -> execution.cleanup().retained())
                .ifPresent(execution -> files.writeExecution(withCleanup(execution, cleanup)));
        if (!files.hasResult()) {
            return;
        }
        RunResult result = files.readResult();
        List<ExecutionResult> executions = result.executions().stream()
                .map(execution -> execution.workload().id().equals(workloadId) && execution.cleanup().retained()
                        ? withCleanup(execution, cleanup) : execution)
                .toList();
        files.writeResult(with(result, executions, result.problems()));
    }

    private static ExecutionResult withCleanup(ExecutionResult execution, CleanupResult cleanup) {
        return new ExecutionResult(execution.workload(), execution.planned(), execution.batchId(), execution.verdict(),
                execution.metrics(), execution.matching(), execution.checks(), execution.preparation(),
                execution.generator(), cleanup, execution.notes(), execution.correctness(),
                execution.timing());
    }

    static void finishStatus(RunDirectory files, RunResult result) {
        files.writeStatus(new RunStatus("1", result.runId(), RunStatus.State.FINISHED, RunStatus.Stage.PUBLISH, null,
                result.executions().size(), result.executions().size(), result.finishedAt(), result.verdict(), null));
    }
}
