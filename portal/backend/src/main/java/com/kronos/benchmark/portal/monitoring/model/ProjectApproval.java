package com.kronos.benchmark.portal.monitoring.model;

import java.time.Instant;

/**
 * An administrator has confirmed that Kronos may read measurements of a Google Cloud project for this owner. Google asks
 * for its own permission as well: the owner of the project grants it there.
 *
 * @param owner whose applications it is for. Null: applications without an owner
 */
public record ProjectApproval(String owner, String projectId, String approvedBy, Instant approvedAt) {
}
