package com.kronos.benchmark.portal.dto.request;

import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunOptions;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record StartRunRequest(@NotBlank String applicationId, @NotNull Preset preset, @Valid Options options) {

    /** Null means the default. The upper limits protect this computer from typing errors. */
    public record Options(
            @Min(1) @Max(5_000) Integer users,
            @Min(1) @Max(1_500) Integer ratePerSecond,
            @Min(1) @Max(600) Integer durationSeconds,
            @Min(1) @Max(10_000) Integer maxVUs,
            @DecimalMin("0.01") @DecimalMax("1000000") BigDecimal openingBalance) {
    }

    public RunOptions toRunOptions() {
        return options == null ? RunOptions.DEFAULTS : new RunOptions(options.users(), options.ratePerSecond(),
                options.durationSeconds(), null, options.maxVUs(), options.openingBalance());
    }
}
