package com.kronos.benchmark.portal.application.model;

import java.time.Instant;

/**
 * An administrator has confirmed that the owner may send load to a destination.
 *
 * @param owner  whose applications it is for. Null: applications without an owner
 * @param origin scheme, host and port, for example https://parking.example.org
 */
public record TargetApproval(String owner, String origin, String approvedBy, Instant approvedAt) {
}
