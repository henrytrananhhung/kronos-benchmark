package com.kronos.benchmark.portal.model.application;

import java.time.Instant;

/** The role of every registered participant, including those registered later. */
public record EveryoneGrant(ApplicationRole role, Instant grantedAt, String grantedBy) {
}
