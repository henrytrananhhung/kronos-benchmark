package com.kronos.benchmark.portal.access.model;

import java.util.List;

/**
 * What the VM says when an administrator stops Kronos (decision 112).
 *
 * @param stopping whether Kronos and the VM go off
 * @param reasons  why they do not, in whole sentences
 */
public record StopAnswer(boolean stopping, List<String> reasons) {

    /** Nobody has asked since the VM was started. */
    public static final StopAnswer NONE = new StopAnswer(false, List.of());

    public StopAnswer {
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }

    public static StopAnswer refused(String reason) {
        return new StopAnswer(false, List.of(reason));
    }
}
