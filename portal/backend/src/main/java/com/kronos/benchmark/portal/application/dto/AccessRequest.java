package com.kronos.benchmark.portal.application.dto;

import com.kronos.benchmark.portal.application.model.ApplicationRole;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Roles for one or several registered participants at once.
 *
 * @param emails at most 100, checked together: when one cannot get the role, nobody gets it
 * @param role   {@link ApplicationRole#RUNNER} or {@link ApplicationRole#VIEWER}
 */
public record AccessRequest(@NotNull @Size(min = 1, max = 100) List<String> emails, @NotNull ApplicationRole role) {
}
