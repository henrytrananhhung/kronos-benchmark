package com.kronos.benchmark.worker.load;

import com.kronos.benchmark.core.model.run.LoadTiming;
import com.kronos.benchmark.worker.result.GeneratorUsage;
import java.util.List;

/**
 * Everything k6 left behind.
 *
 * @param measuredStartMillis start of the measured part, or null when k6 never got there
 * @param summary             null when k6 did not finish normally
 * @param unreadableLines     record lines that could not be read
 */
public record LoadResult(
        Long measuredStartMillis,
        List<OperationRecord> records,
        int unreadableLines,
        K6Summary summary,
        GeneratorUsage usage,
        LoadTiming timing) {

    public LoadResult {
        records = List.copyOf(records);
    }
}
