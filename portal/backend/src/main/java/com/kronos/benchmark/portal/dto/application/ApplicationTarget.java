package com.kronos.benchmark.portal.dto.application;

import java.time.Instant;

/**
 * The destination of the load of an application, and whether it may be used.
 *
 * @param origin     scheme, host and port of the base URL, or null when it has none yet
 * @param approvedBy the administrator who approved it, or null
 */
public record ApplicationTarget(String origin, TargetStatus status, String approvedBy, Instant approvedAt) {
}
