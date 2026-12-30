package com.kronos.benchmark.core.model.monitoring;

/** Whether the infrastructure of the application takes part, besides that of Kronos. */
public enum TargetState {
    NOT_SET_UP,
    /** No administrator had approved the project. */
    NOT_APPROVED,
    INCLUDED,
    /** The approval was withdrawn before the collection had finished. */
    WITHDRAWN
}
