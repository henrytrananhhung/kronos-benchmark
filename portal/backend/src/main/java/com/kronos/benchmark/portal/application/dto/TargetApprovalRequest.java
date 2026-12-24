package com.kronos.benchmark.portal.application.dto;

import jakarta.validation.constraints.NotBlank;

/** @param origin the destination that the administrator has seen, so that a later change of the address is not approved */
public record TargetApprovalRequest(@NotBlank String origin) {
}
