package com.kronos.benchmark.core.model.monitoring;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The infrastructure of one application, in one Google Cloud project. The names become part of addresses and filters, so
 * portal and monitor both refuse whatever is not a plain name.
 */
public record MonitoringTarget(String projectId, List<MonitoredResource> resources) {

    private static final Pattern PROJECT = Pattern.compile("[a-z][a-z0-9-]{4,28}[a-z0-9]");
    private static final Pattern NAME = Pattern.compile("[a-z]([a-z0-9-]{0,95}[a-z0-9])?");
    private static final Pattern REGION = Pattern.compile("[a-z]+(-[a-z]+)+[0-9]{1,2}");

    public MonitoringTarget {
        resources = resources == null ? List.of() : List.copyOf(resources);
    }

    /** The part that official runs need, so that a change of an optional resource changes nothing for them. */
    public MonitoringTarget requiredPart() {
        return new MonitoringTarget(projectId,
                resources.stream().filter(resource -> resource.type().required()).toList());
    }

    /** Why it cannot be used, in sentences for the person who entered it. Empty when it can. */
    public List<String> problems() {
        List<String> problems = new ArrayList<>();
        if (projectId == null || !PROJECT.matcher(projectId).matches()) {
            problems.add("The project ID has 6 to 30 characters: lower-case letters, digits and hyphens");
        }
        if (resources.isEmpty()) {
            problems.add("Name at least one resource");
        }
        for (ResourceType type : ResourceType.values()) {
            long count = resources.stream().filter(resource -> resource.type() == type).count();
            if (count > type.limit()) {
                problems.add(type.limit() == 0 ? "A " + type.label() + " cannot be chosen"
                        : "At most " + type.limit() + " of this kind: " + type.label());
            }
        }
        resources.forEach(resource -> check(resource, problems));
        if (new HashSet<>(resources).size() < resources.size()) {
            problems.add("The same resource is named twice");
        }
        return List.copyOf(problems);
    }

    private static void check(MonitoredResource resource, List<String> problems) {
        if (resource.type() == null) {
            problems.add("Choose the kind of every resource");
            return;
        }
        if (resource.name() == null || !NAME.matcher(resource.name()).matches()) {
            problems.add("The name of a " + resource.type().label()
                    + " has lower-case letters, digits and hyphens only, and starts with a letter");
        }
        if (resource.type().regional()) {
            if (resource.region() == null || !REGION.matcher(resource.region()).matches()) {
                problems.add("A " + resource.type().label() + " needs its region, such as asia-southeast1");
            }
        } else if (resource.region() != null) {
            problems.add("A " + resource.type().label() + " has no region here");
        }
    }
}
