package com.kronos.benchmark.portal.dto.run;

import com.kronos.benchmark.portal.model.run.Visibility;
import jakarta.validation.constraints.NotNull;

public record VisibilityRequest(@NotNull Visibility visibility) {
}
