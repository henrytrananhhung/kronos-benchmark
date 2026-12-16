package com.kronos.benchmark.portal.dto.request;

import com.kronos.benchmark.core.model.run.OperationMix;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.RunOptions;
import com.kronos.benchmark.core.model.run.Workload;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * A benchmark to start, or to show before the start. Which options a preset allows, the official rules and the limits
 * of the runner are checked by {@link com.kronos.benchmark.core.model.run.Workloads}, the same code the worker uses.
 */
public record StartRunRequest(@NotBlank String applicationId, @NotNull Preset preset, @Valid Options options) {

    /** Null means the default. */
    public record Options(
            Integer users,
            Integer ratePerSecond,
            Integer durationSeconds,
            Integer preAllocatedVUs,
            Integer maxVUs,
            @DecimalMin("0.01") @DecimalMax("1000000") BigDecimal openingBalance,
            Workload.Type shape,
            Integer executions,
            OperationMix mix) {
    }

    public RunOptions toRunOptions() {
        return options == null ? RunOptions.DEFAULTS : new RunOptions(options.users(), options.ratePerSecond(),
                options.durationSeconds(), options.preAllocatedVUs(), options.maxVUs(), options.openingBalance(),
                options.shape(), options.executions(), options.mix());
    }
}
