package com.kronos.benchmark.portal.dto.run;

import java.util.List;

/**
 * Whether a benchmark could start now, with everything that was looked at. It is an answer for the page; the start checks
 * the same again and decides.
 *
 * @param ready whether no condition blocks the start
 */
public record StartReadiness(boolean ready, List<StartCondition> conditions) {

    public StartReadiness(List<StartCondition> conditions) {
        this(conditions.stream().noneMatch(condition -> condition.state().blocks()), List.copyOf(conditions));
    }
}
