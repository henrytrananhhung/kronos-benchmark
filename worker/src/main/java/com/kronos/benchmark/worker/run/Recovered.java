package com.kronos.benchmark.worker.run;

import java.util.List;

/**
 * What a recovery did.
 *
 * @param batches batches whose test data is removed now
 * @param runs    runs that have a result now
 */
public record Recovered(List<String> batches, List<String> runs) {
}
