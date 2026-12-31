package com.kronos.benchmark.portal.model.monitoring;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kronos.benchmark.core.model.monitoring.MonitoredResource;
import com.kronos.benchmark.core.model.monitoring.MonitoringTarget;
import java.time.Instant;
import java.util.List;
import lombok.With;

/**
 * Where an application runs, for official benchmarks on a Kronos with infrastructure monitoring (decision 108).
 *
 * @param where           chosen by whoever manages the application
 * @param platform        what it runs on when Kronos cannot monitor it yet, such as "GKE"; otherwise null
 * @param notPart         resources of the required kinds in the project that do not serve this application
 * @param confirmation    that no other resource of the required kinds serves the application, or null
 * @param outsideApproval an administrator's confirmation that the application runs outside Google Cloud, or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Hosting(
        HostingLocation where, @With String platform, List<MonitoredResource> notPart, @With Confirmation confirmation,
        @With Approval outsideApproval) {

    /**
     * Counts only for what it confirmed: a change of a required resource or of {@code notPart} needs a new one.
     *
     * @param target  the settings at that moment
     * @param notPart the resources marked as not part of the application at that moment
     */
    public record Confirmation(String by, Instant at, MonitoringTarget target, List<MonitoredResource> notPart) {

        public Confirmation {
            notPart = required(notPart);
        }
    }

    public record Approval(String by, Instant at) {
    }

    public Hosting {
        notPart = required(notPart);
    }

    /** Whether the confirmation is for exactly these settings, apart from optional resources. */
    public boolean confirms(MonitoringTarget target) {
        return confirmation != null && confirmation.target().requiredPart().equals(target.requiredPart())
                && confirmation.notPart().equals(notPart);
    }

    /** Nobody has to say anything about optional kinds, so marks of them in older files mean nothing any more. */
    private static List<MonitoredResource> required(List<MonitoredResource> resources) {
        return resources == null ? List.of() : resources.stream().filter(resource -> resource.type().required()).toList();
    }
}
