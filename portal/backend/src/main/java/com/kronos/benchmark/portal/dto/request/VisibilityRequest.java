package com.kronos.benchmark.portal.dto.request;

import com.kronos.benchmark.portal.model.Visibility;
import jakarta.validation.constraints.NotNull;

public record VisibilityRequest(@NotNull Visibility visibility) {
}
