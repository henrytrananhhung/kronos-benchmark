package com.kronos.benchmark.portal.dto.monitoring;

import com.kronos.benchmark.core.model.run.GeneratorSample;
import com.kronos.benchmark.core.model.run.LoadTiming;
import java.util.List;

/** The load times of one execution, and the load generator per second. */
public record MeasuredExecution(String id, LoadTiming timing, List<Second> generator) {

    /** @param second counted from the start of the measured load, or of the whole load when nothing was measured */
    public record Second(long second, GeneratorSample values) {
    }
}
