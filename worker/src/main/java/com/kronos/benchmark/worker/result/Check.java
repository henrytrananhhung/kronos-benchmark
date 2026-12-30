package com.kronos.benchmark.worker.result;

import java.util.List;
import lombok.With;

/** Result of one rule. */
public record Check(
        String id,
        CheckGroup group,
        @With CheckStatus status,
        String description,
        String expected,
        @With String actual,
        EvidenceSource evidence,
        List<String> offenders,
        int offenderCount,
        String hint) {

    private static final int SHOWN_OFFENDERS = 20;

    /** Shows only the first offenders, but keeps their number. */
    public Check {
        offenders = List.copyOf(offenders.subList(0, Math.min(SHOWN_OFFENDERS, offenders.size())));
    }
}
