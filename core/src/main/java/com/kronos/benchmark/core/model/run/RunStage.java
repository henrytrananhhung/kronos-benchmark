package com.kronos.benchmark.core.model.run;

/** The steps of a run, in their order. */
public enum RunStage {
    VALIDATE,
    SEED,
    PREPARE,
    EXECUTE,
    AUDIT,
    VERIFY,
    CLEANUP,
    PUBLISH
}
