package com.kronos.benchmark.portal.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.PresetCategory;
import com.kronos.benchmark.core.model.run.RunOptions;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.run.WorkloadType;
import com.kronos.benchmark.core.model.run.Workloads;
import com.kronos.benchmark.portal.dto.workload.WorkloadExecution;
import com.kronos.benchmark.portal.dto.workload.WorkloadOptions;
import com.kronos.benchmark.portal.dto.workload.WorkloadPreview;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class WorkloadMapperTest {

    private final WorkloadMapper mapper = Mappers.getMapper(WorkloadMapper.class);

    @Test
    @DisplayName("every option of a request reaches the plan, and no options mean the defaults")
    void options() {
        assertThat(mapper.toRunOptions(new WorkloadOptions(1, 2, 3, 4, 5, new BigDecimal("6.50"),
                WorkloadType.SUSTAINED, 7, ParkingBenchmark.STANDARD_MIX))).isEqualTo(new RunOptions(1, 2, 3, 4, 5,
                new BigDecimal("6.50"), WorkloadType.SUSTAINED, 7, ParkingBenchmark.STANDARD_MIX));
        assertThat(mapper.toRunOptions(null)).isEqualTo(RunOptions.DEFAULTS);
    }

    @Test
    @DisplayName("a preview shows the numbers of the plan and their sum")
    void preview() {
        List<Workload> workloads = Workloads.of(Preset.FULL, RunOptions.DEFAULTS);

        WorkloadPreview preview = mapper.toPreview(Preset.FULL, workloads);

        assertThat(preview.official()).isTrue();
        assertThat(preview.category()).isEqualTo(PresetCategory.OFFICIAL);
        assertThat(preview.scheduledOperations()).isEqualTo(271_000);
        Workload sustained = workloads.getLast();
        assertThat(preview.executions()).hasSize(2).last().isEqualTo(new WorkloadExecution(sustained.id(),
                WorkloadType.SUSTAINED, sustained.users(), sustained.spaces(), sustained.ratePerSecond(),
                sustained.durationSeconds(), sustained.preAllocatedVUs(), sustained.maxVUs(), sustained.mix(), 270_000,
                sustained.planned(), sustained.warmUpSeconds(), sustained.warmUpOperations()));
    }
}
