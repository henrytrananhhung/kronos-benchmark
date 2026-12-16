package com.kronos.benchmark.portal.model;

import java.time.Instant;

/** @param configuration JSON text */
public record StoredApplication(String id, String configuration, Instant updatedAt) {
}
