package com.kronos.benchmark.portal.monitoring.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.MonitoringTarget;
import com.kronos.benchmark.core.model.monitoring.ResourceType;
import java.time.Instant;
import java.util.List;
import lombok.With;

/**
 * Where an application runs, for official benchmarks on a Kronos with infrastructure monitoring (decision 108).
 *
 * @param where           chosen by whoever manages the application
 * @param platform        what it runs on when Kronos cannot monitor it yet, such as "GKE"; otherwise null
 * @param notPart         resources in the project that do not serve this application
 * @param confirmation    that the named resources serve all of the application's requests, or null
 * @param outsideApproval an administrator's confirmation that the application runs outside Google Cloud, or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Hosting(
        Where where, @With String platform, List<MonitoredResource> notPart, @With Confirmation confirmation,
        @With Approval outsideApproval) {

    public enum Where {
        /** Cloud Run, with Cloud SQL and Memorystore for Redis: monitored, and required for official runs. */
        GOOGLE_CLOUD,
        /** Google Cloud, on something that Kronos cannot monitor yet: no official runs. */
        GOOGLE_CLOUD_UNSUPPORTED,
        /** No infrastructure evidence is possible; an administrator confirms it. */
        OUTSIDE_GOOGLE_CLOUD
    }

    /**
     * Counts only for what it confirmed: a change of the settings or of {@code notPart} needs a new one.
     *
     * @param target  the settings at that moment
     * @param notPart the resources marked as not part of the application at that moment
     * @param notUsed kinds that the application does not use, said explicitly because Kronos could not look for them:
     *                Google said that their API is disabled in the project. Absence that Kronos verified needs no word
     */
    public record Confirmation(
            String by, Instant at, MonitoringTarget target, List<MonitoredResource> notPart,
            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<ResourceType> notUsed) {

        public Confirmation {
            notPart = notPart == null ? List.of() : List.copyOf(notPart);
            notUsed = notUsed == null ? List.of() : List.copyOf(notUsed);
        }

        public Confirmation(String by, Instant at, MonitoringTarget target, List<MonitoredResource> notPart) {
            this(by, at, target, notPart, List.of());
        }
    }

    public record Approval(String by, Instant at) {
    }

    public Hosting {
        notPart = notPart == null ? List.of() : List.copyOf(notPart);
    }

    /** Whether the confirmation is for exactly these settings. */
    public boolean confirms(MonitoringTarget target) {
        return confirmation != null && confirmation.target().equals(target) && confirmation.notPart().equals(notPart);
    }

    /** Whether the owner said, in a confirmation that still counts, that the application uses nothing of this kind. */
    public boolean confirmsNotUsed(MonitoringTarget target, ResourceType type) {
        return confirms(target) && confirmation.notUsed().contains(type);
    }
}
