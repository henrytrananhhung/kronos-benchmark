package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.model.monitoring.MissingReason;
import lombok.AccessLevel;
import lombok.Getter;

/** Google did not give the answer. Carries only the kind of problem, because its texts name projects and accounts. */
public final class GoogleException extends RuntimeException {

    @Getter(AccessLevel.PACKAGE)
    private final MissingReason reason;

    GoogleException(MissingReason reason) {
        super("Google Cloud did not answer as needed: " + reason);
        this.reason = reason;
    }
}
