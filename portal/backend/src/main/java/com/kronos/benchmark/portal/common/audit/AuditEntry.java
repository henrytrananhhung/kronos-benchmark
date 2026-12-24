package com.kronos.benchmark.portal.common.audit;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/**
 * One change that a person made, for the administrators. It names people and applications, never a key or a
 * configuration.
 *
 * @param actor         who made the change, from the verified sign-in
 * @param action        for example {@code ACCESS_GRANTED}
 * @param applicationId the application concerned, or null
 * @param subject       the person or run concerned, or null
 * @param detail        for example the role, or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuditEntry(Instant at, String actor, String action, String applicationId, String subject, String detail) {
}
