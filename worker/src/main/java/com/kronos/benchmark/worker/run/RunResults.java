package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration.Application;
import com.kronos.benchmark.core.model.run.RunStatus;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.validator.ContractSchema;
import com.kronos.benchmark.core.validator.ValidationIssue;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.result.ExecutionResult;
import com.kronos.benchmark.worker.result.RunResult;
import com.kronos.benchmark.worker.state.RunDirectory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Combines the executions to the authoritative result and writes it. */
final class RunResults {

    private static final List<String> PROVISIONAL_REASONS = List.of(
            "The loss tolerance is a proposal and not approved yet",
            "The request timeout is a proposal and not approved yet",
            "The rule for open work and the settlement time are proposals and not approved yet",
            "The minimum financial evidence is a proposal and not approved yet");
    private static final String RACE_REASON = "There is no approved limit for the time between the first and the last "
            + "request of the race. The measured time is reported, not judged";

    private RunResults() {
    }

    /** @param events what happened to the run itself, as opposed to one of its executions */
    static RunResult combine(
            RunSpec spec, Application application, List<ExecutionResult> executions, boolean cancelled,
            List<String> events) {
        List<String> problems = new ArrayList<>(events);
        for (ExecutionResult execution : executions) {
            String name = execution.workload().id() + ": ";
            if (execution.metrics() == null) {
                execution.notes().forEach(note -> problems.add(name + note));
            }
            if (!execution.cleanup().confirmed()) {
                problems.add(name + "the test data is not removed. " + execution.cleanup().detail());
            }
        }
        List<Verdict> verdicts = new ArrayList<>(executions.stream().map(ExecutionResult::verdict).toList());
        if (executions.size() < spec.workloads().size()) {
            problems.add("Only " + executions.size() + " of " + spec.workloads().size() + " workloads have a result");
            verdicts.add(Verdict.INCOMPLETE);
        }
        return new RunResult("1", spec.benchmark(), spec.runId(), application, spec.preset(), spec.createdAt(),
                Instant.now(), Verdict.worstOf(verdicts), true, provisionalReasons(spec), cancelled, spec.limits(),
                executions, problems);
    }

    private static List<String> provisionalReasons(RunSpec spec) {
        List<String> reasons = new ArrayList<>(PROVISIONAL_REASONS);
        if (spec.workloads().stream().anyMatch(Workload::isRace)) {
            reasons.add(RACE_REASON);
        }
        return reasons;
    }

    /** Writes the result after checking it against the published schema. */
    static void publish(RunDirectory files, RunResult result) {
        List<ValidationIssue> issues =
                ContractSchema.RUN_RESULT.validate(JsonMappers.standard().valueToTree(result));
        if (!issues.isEmpty()) {
            throw new KronosException("The result does not fit its own schema at " + issues.getFirst().location()
                    + ": " + issues.getFirst().message());
        }
        files.writeResult(result);
        finishStatus(files, result);
    }

    static void finishStatus(RunDirectory files, RunResult result) {
        files.writeStatus(new RunStatus("1", result.runId(), RunStatus.State.FINISHED, RunStatus.Stage.PUBLISH, null,
                result.executions().size(), result.executions().size(), result.finishedAt(), result.verdict(), null));
    }
}
