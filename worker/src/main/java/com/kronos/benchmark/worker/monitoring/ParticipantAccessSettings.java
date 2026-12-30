package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.exception.KronosException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * What the deployment says about the access of participants.
 *
 * @param resource       the IAP resource of the portal, {@code projects/<number>/iap_web/compute/services/<id>}
 * @param domains        domains whose accounts may be participants, lower case
 * @param changesEnabled false: only list
 * @param accessFile     {@code access.json}, for the administrators
 */
public record ParticipantAccessSettings(String resource, List<String> domains, boolean changesEnabled, Path accessFile) {

    /** Empty when the deployment names no resource or no domain: then there is nothing to read. */
    public static Optional<ParticipantAccessSettings> from(Map<String, String> variables) {
        String resource = variables.getOrDefault("KRONOS_IAP_RESOURCE", "").trim();
        List<String> domains = Arrays.stream(variables.getOrDefault("KRONOS_PARTICIPANT_DOMAINS", "").split(","))
                .map(domain -> domain.trim().toLowerCase(Locale.ROOT)).filter(domain -> !domain.isEmpty())
                .distinct().toList();
        if (resource.isEmpty() || domains.isEmpty()) {
            return Optional.empty();
        }
        if (!IapPolicy.RESOURCE.matcher(resource).matches()) {
            throw new KronosException("KRONOS_IAP_RESOURCE is not an IAP resource of a backend service");
        }
        return Optional.of(new ParticipantAccessSettings(resource, domains,
                "enabled".equals(variables.getOrDefault("KRONOS_ACCESS_CHANGES", "disabled")),
                Path.of(variables.getOrDefault("KRONOS_ACCESS_FILE", "/config/access.json"))));
    }
}
