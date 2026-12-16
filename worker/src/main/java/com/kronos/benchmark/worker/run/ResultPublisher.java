package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.validator.ContractSchema;
import com.kronos.benchmark.core.validator.ValidationIssue;
import com.kronos.benchmark.worker.model.RunStatus;
import com.kronos.benchmark.worker.result.RunResult;
import com.kronos.benchmark.worker.state.RunDirectory;
import java.util.List;

/** Writes the authoritative result after checking it against the published schema. */
final class ResultPublisher {

    static final List<String> PROVISIONAL_REASONS = List.of(
            "The loss tolerance is a proposal and not approved yet",
            "The request timeout is a proposal and not approved yet",
            "The rule for open work and the settlement time are proposals and not approved yet",
            "The minimum financial evidence is a proposal and not approved yet");

    private ResultPublisher() {
    }

    static void publish(RunDirectory files, RunResult result) {
        List<ValidationIssue> issues =
                ContractSchema.RUN_RESULT.validate(JsonMappers.standard().valueToTree(result));
        if (!issues.isEmpty()) {
            throw new KronosException("The result does not fit its own schema at " + issues.getFirst().location()
                    + ": " + issues.getFirst().message());
        }
        files.writeResult(result);
        files.writeStatus(new RunStatus("1", result.runId(), RunStatus.State.FINISHED, RunStatus.Stage.PUBLISH, null,
                result.executions().size(), result.executions().size(), result.finishedAt(), result.verdict()));
    }
}
