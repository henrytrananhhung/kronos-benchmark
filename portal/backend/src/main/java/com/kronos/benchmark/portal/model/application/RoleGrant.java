package com.kronos.benchmark.portal.model.application;

import java.time.Instant;

/**
 * The role of one person on an application.
 *
 * @param email     a registered participant, in lower case
 * @param role      {@link ApplicationRole#RUNNER} or {@link ApplicationRole#VIEWER}
 * @param grantedBy who gave it, or null for a grant from before decision 106
 */
public record RoleGrant(String email, ApplicationRole role, Instant grantedAt, String grantedBy) {
}
