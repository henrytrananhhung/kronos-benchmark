package com.kronos.benchmark.core.model.run;

import java.util.Collection;

/** Results from best to worst. The worst one decides. */
public enum Verdict {
    PASS,
    /** Kronos did not deliver the agreed load. */
    INVALID,
    /** Evidence is missing. */
    INCOMPLETE,
    /** A violation is proven. */
    FAIL;

    /** Without any results, nothing is proven. */
    public static Verdict worstOf(Collection<Verdict> verdicts) {
        return verdicts.stream().max(Verdict::compareTo).orElse(INCOMPLETE);
    }
}
