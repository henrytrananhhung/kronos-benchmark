package com.kronos.benchmark.portal.run.dto;

import com.kronos.benchmark.portal.run.Visibility;
import jakarta.validation.constraints.NotNull;

public record VisibilityRequest(@NotNull Visibility visibility) {
}
