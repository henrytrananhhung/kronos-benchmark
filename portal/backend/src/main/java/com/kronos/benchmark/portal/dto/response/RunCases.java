package com.kronos.benchmark.portal.dto.response;

import java.util.List;
import java.util.Map;

/**
 * The response cases that a run was started with, so that its findings refer to the setup it really tested and not to
 * the setup as it is now. Only the meaning of each case is given: no address, header, template or other literal of
 * the configuration, and no credential.
 *
 * @param outdated   whether the saved setup or the management key has changed since the run, or the application no
 *                   longer exists. Also true when the tested setup is not known
 * @param operations for each operation of the configuration ("reserve", "spaces", "deposit"), its cases in order
 */
public record RunCases(String runId, boolean outdated, Map<String, List<Case>> operations) {

    /**
     * @param as     the outcome the case stands for, for example "REJECTED"
     * @param reason the business reason, or null
     */
    public record Case(String as, String reason) {
    }
}
