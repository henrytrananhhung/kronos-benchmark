package com.kronos.benchmark.portal.monitoring.model;

/**
 * Whether a run needs infrastructure evidence, decided by the portal at its start and never changed afterwards (decision
 * 108). Runs from before have none: their official record is not assessed.
 */
public record EvidenceDecision(boolean required, Basis basis) {

    public enum Basis {
        /** An official run of an application on Google Cloud, on a Kronos with monitoring. */
        GOOGLE_CLOUD,
        /** An administrator confirmed that the application runs outside Google Cloud. */
        OUTSIDE_GOOGLE_CLOUD,
        /** This Kronos has no infrastructure monitoring, such as the local one. */
        MONITORING_OFF,
        /** A trial or a custom benchmark. */
        NOT_OFFICIAL
    }

    public static EvidenceDecision notRequired(Basis basis) {
        return new EvidenceDecision(false, basis);
    }
}
