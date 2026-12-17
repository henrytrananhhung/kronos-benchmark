package com.kronos.benchmark.worker.result;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kronos.benchmark.core.model.operation.Outcome;
import java.util.Map;

/**
 * When accepted work was finished, as opposed to when the application answered. Only for applications that accept
 * requests and decide later, and only for the measured part.
 *
 * @param openAtLoadEnd          accepted operations that were not proven to be finished when the measured part ended.
 *                               Null for a race
 * @param backlogGrowthPerSecond see the rule performance.keeps-pace. Null for a shorter load, or when a completion
 *                               time is missing
 * @param settled                whether the application reported that nothing is open
 * @param settlementMillis       elapsed time from the end of the load until it reported that, or null when it did not.
 *                               Asked once per second
 * @param clockUncertaintyMillis by how much the completion times can be wrong at most because the clocks differ, or
 *                               null without an audit
 */
public record Completion(
        Part total,
        Map<String, Part> byOperation,
        Long openAtLoadEnd,
        Double backlogGrowthPerSecond,
        boolean settled,
        Long settlementMillis,
        Long clockUncertaintyMillis) {

    /**
     * @param accepted    operations that were answered with "accepted"
     * @param completed   those with a final outcome in the audit
     * @param outstanding those without one, so accepted = completed + outstanding
     * @param withoutTime completed ones whose completion time cannot be true. They have no sample in the latency
     * @param latency     from sending the request until the application had finished the work
     * @param outcomes    what became of the accepted operations. PENDING are those that are outstanding. Null in the
     *                    first results with this part
     * @param rejectionReasons of the refused ones, or null as well
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Part(long accepted, long completed, long outstanding, long withoutTime, Latency latency,
            Map<Outcome, Long> outcomes, Map<String, Long> rejectionReasons) {
    }
}
