package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.Outcome;

/**
 * One request and its answer. Every request has a user of its own.
 *
 * @param status 0 when there was no answer
 */
public record AuthenticationProbe(
        BenchmarkOperation operation, ProbeLogin login, String userId, int status, Outcome outcome) {

    boolean isRefused() {
        return status == 401 || status == 403;
    }

    boolean isAccepted() {
        return !isRefused() && (outcome == Outcome.SUCCESS || outcome == Outcome.PENDING);
    }

    String describe() {
        String answer = status == 0 ? "no answer" : "HTTP " + status;
        return login.words() + ": " + answer
                + (isAccepted() ? outcome == Outcome.PENDING ? ", accepted" : ", successful" : "");
    }
}
