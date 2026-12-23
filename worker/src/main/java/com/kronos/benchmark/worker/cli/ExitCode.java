package com.kronos.benchmark.worker.cli;

import com.kronos.benchmark.core.model.run.Verdict;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Exit codes for scripts. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ExitCode {

    static final int OK = 0;
    static final int FAIL = 1;
    static final int USAGE = 2;
    static final int INVALID = 3;
    static final int INCOMPLETE = 4;
    static final int REFUSED = 5;

    static int of(Verdict verdict) {
        return switch (verdict) {
            case PASS -> OK;
            case FAIL -> FAIL;
            case INVALID -> INVALID;
            case INCOMPLETE -> INCOMPLETE;
        };
    }
}
