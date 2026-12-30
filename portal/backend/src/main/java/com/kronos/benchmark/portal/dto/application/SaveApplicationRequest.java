package com.kronos.benchmark.portal.dto.application;

import jakarta.validation.constraints.NotBlank;

/** @param configuration JSON text, so that it is stored exactly as it was written */
public record SaveApplicationRequest(@NotBlank String configuration) {
}
