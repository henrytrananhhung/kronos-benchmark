package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.core.validator.ValidationIssue;
import java.util.List;

/** @param issues places in the configuration that need a change */
public record ErrorResponse(String code, String message, List<ValidationIssue> issues) {
}
