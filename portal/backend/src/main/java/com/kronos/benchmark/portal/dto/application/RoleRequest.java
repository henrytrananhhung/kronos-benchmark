package com.kronos.benchmark.portal.dto.application;

import com.kronos.benchmark.portal.model.application.ApplicationRole;
import jakarta.validation.constraints.NotNull;

/** @param role {@link ApplicationRole#RUNNER} or {@link ApplicationRole#VIEWER} */
public record RoleRequest(@NotNull ApplicationRole role) {
}
