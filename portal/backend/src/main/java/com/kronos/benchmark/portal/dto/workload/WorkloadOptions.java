package com.kronos.benchmark.portal.dto.workload;

import com.kronos.benchmark.core.model.run.OperationMix;
import com.kronos.benchmark.core.model.run.WorkloadType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;

/** The options of a workload, the same for its preview and for its start. Null means the default. */
public record WorkloadOptions(
        Integer users,
        Integer ratePerSecond,
        Integer durationSeconds,
        Integer preAllocatedVUs,
        Integer maxVUs,
        @DecimalMin("0.01") @DecimalMax("1000000") BigDecimal openingBalance,
        WorkloadType shape,
        Integer executions,
        OperationMix mix) {
}
