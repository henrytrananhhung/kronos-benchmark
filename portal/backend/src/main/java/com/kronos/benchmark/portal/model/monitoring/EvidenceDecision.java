package com.kronos.benchmark.portal.model.monitoring;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import java.util.Arrays;
import java.util.List;

/**
 * Whether a run needs infrastructure evidence, decided by the portal at its start and never changed afterwards (decision
 * 108). Runs from before have none: their official record is not assessed.
 *
 * @param kinds the kinds of resources whose measurements the run needs. Null when it needs none, and in runs from before
 *              Redis became optional: there every measured resource counts, so that their record stays what it was
 */
public record EvidenceDecision(
        boolean required, Basis basis, @JsonInclude(JsonInclude.Include.NON_NULL) List<ResourceType> kinds) {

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

    public EvidenceDecision {
        kinds = kinds == null ? null : List.copyOf(kinds);
    }

    public static EvidenceDecision notRequired(Basis basis) {
        return new EvidenceDecision(false, basis, null);
    }

    /** For an official run on Google Cloud, by the rule of today. */
    public static EvidenceDecision onGoogleCloud() {
        return new EvidenceDecision(true, Basis.GOOGLE_CLOUD,
                Arrays.stream(ResourceType.values()).filter(ResourceType::required).toList());
    }

    /** Whether the record of the run is incomplete without the measurements of such a resource. */
    public boolean needs(ResourceType type) {
        return required && (kinds == null || kinds.contains(type));
    }
}
