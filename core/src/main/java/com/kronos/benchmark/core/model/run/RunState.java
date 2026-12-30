package com.kronos.benchmark.core.model.run;

/** Whether a run is going on or has ended. {@link RunStage} says which step it is at. */
public enum RunState {
    RUNNING,
    FINISHED,
    /** Refused or cancelled before anything was sent. Such a run has no result. */
    NOT_STARTED
}
