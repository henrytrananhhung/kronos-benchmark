package com.kronos.benchmark.portal.integration.dto;

import jakarta.validation.constraints.NotNull;

/** Both parts are JSON text. Nothing is sent to the application. */
public record PreviewRequest(@NotNull String configuration, @NotNull String sampleSeedResponse) {
}
