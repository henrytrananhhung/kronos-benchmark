package com.kronos.benchmark.core.model.monitoring;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Why a value is missing. The texts of Google are never kept, because they name projects and accounts. */
@Getter
@RequiredArgsConstructor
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

    /** Whether a later try can succeed without a person changing something. */
    private final boolean temporary;
}
