package com.kronos.benchmark.portal.model;

import java.time.Instant;

/**
 * Who created an application. It stays after the application is deleted, so its ID stays reserved.
 *
 * @param owner the Google account, or {@code local}
 */
public record ApplicationOwner(String owner, Instant createdAt) {
}
