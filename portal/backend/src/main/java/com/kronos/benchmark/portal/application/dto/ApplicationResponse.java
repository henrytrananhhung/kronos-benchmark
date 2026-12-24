package com.kronos.benchmark.portal.application.dto;

/**
 * @param configuration JSON text as it was saved. Null for somebody whom the owner only lets run the application
 */
public record ApplicationResponse(ApplicationSummary summary, String configuration) {
}
