package com.kronos.benchmark.portal.dto.run;

import java.time.Instant;
import java.util.List;

/**
 * Whether a benchmark could start now, with everything that was looked at. It is an answer for the page; the start checks
 * the same again and decides.
 *
 * @param ready       whether no condition blocks the start
 * @param accessCheck the reading of Google Cloud that the start relies on, or null when it needs none
 */
public record StartReadiness(boolean ready, List<StartCondition> conditions, AccessCheck accessCheck) {

    /**
     * @param needed          whether there is no usable reading, and the monitor can be asked for one now. Asking for this
     *                        answer never does that; the page asks for the check
     * @param checkedAt       when the monitor last answered for the settings of now, or null
     * @param validForSeconds how long that answer still counts
     */
    public record AccessCheck(boolean needed, Instant checkedAt, long validForSeconds) {
    }

    public StartReadiness(List<StartCondition> conditions, AccessCheck accessCheck) {
        this(conditions.stream().noneMatch(condition -> condition.state().blocks()), List.copyOf(conditions),
                accessCheck);
    }
}
