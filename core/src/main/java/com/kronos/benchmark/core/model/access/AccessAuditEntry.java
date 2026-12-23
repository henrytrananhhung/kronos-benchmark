package com.kronos.benchmark.core.model.access;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/**
 * One line of the monitor's audit of participant access. Names people, never a token.
 *
 * @param actor   the administrator whose request it was, or null for a change seen outside Kronos
 * @param action  {@code PARTICIPANT_} and the {@link AccessChangeResult.Kind}, {@code REQUEST_REFUSED} or
 *                {@code CHANGED_OUTSIDE_KRONOS}
 * @param subject the address concerned, or null
 * @param detail  for example Google's reason, or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AccessAuditEntry(Instant at, String actor, String action, String subject, String detail) {
}
