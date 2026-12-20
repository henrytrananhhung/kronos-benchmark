package com.kronos.benchmark.core.model.monitoring;

/** Why a value is missing. The texts of Google are never kept, because they name projects and accounts. */
public enum MissingReason {
    /** Google publishes measurements only after some minutes. */
    NOT_YET_VISIBLE(true),
    NO_PERMISSION(false),
    NOT_FOUND(false),
    /** Google has no measurement for this time. */
    NO_DATA(false),
    API_DISABLED(false),
    /** Google did not answer as expected, also after several tries. */
    ERROR(true);

    private final boolean temporary;

    MissingReason(boolean temporary) {
        this.temporary = temporary;
    }

    /** Whether a later try can succeed without a person changing something. */
    public boolean temporary() {
        return temporary;
    }
}
