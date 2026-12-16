package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.core.validator.ValidationIssue;
import java.util.List;

/** @param configuration JSON text as it was saved */
public record ApplicationResponse(ApplicationSummary summary, String configuration, List<ValidationIssue> issues) {
}
