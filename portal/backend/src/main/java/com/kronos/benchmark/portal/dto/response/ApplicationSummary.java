package com.kronos.benchmark.portal.dto.response;

import java.time.Instant;

/**
 * @param valid    whether a benchmark can start with this configuration
 * @param keySaved whether there is a management key for the current address
 */
public record ApplicationSummary(
        String id, String name, String baseUrl, Instant updatedAt, boolean valid, boolean keySaved) {
}
