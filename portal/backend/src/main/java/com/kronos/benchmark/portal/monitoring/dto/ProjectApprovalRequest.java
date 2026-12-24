package com.kronos.benchmark.portal.monitoring.dto;

import jakarta.validation.constraints.NotBlank;

/** @param projectId the project that the administrator has seen, so that a later change is not approved */
public record ProjectApprovalRequest(@NotBlank String projectId) {
}
