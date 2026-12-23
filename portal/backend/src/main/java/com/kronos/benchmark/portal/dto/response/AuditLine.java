package com.kronos.benchmark.portal.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/**
 * One line of the audit, from the portal or from the monitor.
 *
 * @param source {@code PORTAL} (roles, sharing, approvals, requested access changes) or {@code MONITOR} (what was done
 *               to the IAP policy, and changes seen outside Kronos)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuditLine(
        Instant at, String source, String actor, String action, String applicationId, String subject, String detail) {
}
