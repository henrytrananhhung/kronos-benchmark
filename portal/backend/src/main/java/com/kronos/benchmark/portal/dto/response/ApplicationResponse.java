package com.kronos.benchmark.portal.dto.response;


/** @param configuration JSON text as it was saved */
public record ApplicationResponse(ApplicationSummary summary, String configuration) {
}
