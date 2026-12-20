package com.kronos.benchmark.core.model.run;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/**
 * When the load of one execution really ran, by the clock of the computer that sent it.
 *
 * @param loadStartedAt just before k6 was started
 * @param measuredFrom  the common start of a race, or the first measured arrival of a constant load. Null when k6 never
 *                      got there
 * @param measuredTo    the last answer of a race, or the planned end of a constant load
 * @param loadEndedAt   when k6 had ended
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LoadTiming(Instant loadStartedAt, Instant measuredFrom, Instant measuredTo, Instant loadEndedAt) {
}
