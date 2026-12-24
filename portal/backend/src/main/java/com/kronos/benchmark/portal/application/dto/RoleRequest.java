package com.kronos.benchmark.portal.application.dto;

import com.kronos.benchmark.portal.application.model.ApplicationRole;
import jakarta.validation.constraints.NotNull;

/** @param role {@link ApplicationRole#RUNNER} or {@link ApplicationRole#VIEWER} */
public record RoleRequest(@NotNull ApplicationRole role) {
}
