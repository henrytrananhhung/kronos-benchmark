package com.kronos.benchmark.portal.model.application;

import java.time.Instant;

/** A person whose access the owner ended while the application was shared with all. */
public record AccessExclusion(String email, Instant excludedAt, String excludedBy) {
}
