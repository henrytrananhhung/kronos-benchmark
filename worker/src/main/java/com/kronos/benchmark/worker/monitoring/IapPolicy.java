package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.access.AccessChangeResult.Kind;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Reads and changes the IAP policy of the portal by the rules of {@code iam/access.sh} (decision 107): only {@code user:}
 * members of the binding of the entry role without a condition are changed. Every other binding, member, condition,
 * audit configuration and field stays exactly as Google sent it.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class IapPolicy {

    /** What names the policy of a backend service. */
    public static final Pattern RESOURCE = Pattern.compile("projects/[0-9]+/iap_web/compute/services/[A-Za-z0-9_-]+");
    static final String ENTRY_ROLE = "roles/iap.httpsResourceAccessor";
    /** The role with which the launcher reads this policy, see {@code infra/gcp/provision/launcher.sh}. */
    private static final String LAUNCHER_ROLE = "/roles/kronosLauncher";
    private static final String USER = "user:";

    /**
     * @param policy   the changed policy, a copy; the original is unchanged
     * @param outcomes per address: {@code ADDED}, {@code ALREADY_PRESENT}, {@code REMOVED}, {@code NOT_PRESENT} or
     *                 {@code OUTSIDE_KRONOS}
     * @param changed  whether Google needs to be asked at all
     */
    record Edit(ObjectNode policy, Map<String, Kind> outcomes, boolean changed) {
    }

    /**
     * @param participants accounts with the entry role of their own, in the allowed domains, without administrators
     * @param outside      other holders of the entry role, as Google names them; conditional ones marked
     * @param otherRoles   every other role on the policy, except the one of the launcher of Kronos
     * @param members      every holder of the entry role, to tell what changed between two readings
     */
    record Reading(List<String> participants, List<String> outside, List<String> otherRoles, Set<String> members) {
    }

    /** Google's answer with the policy, in the version that also shows conditions. */
    public static GoogleClient.Answer fetch(GoogleClient client, String resource) {
        ObjectNode body = JsonMappers.standard().createObjectNode();
        body.putObject("options").put("requestedPolicyVersion", 3);
        return client.post(client.addresses().iap(), "/v1/" + resource + ":getIamPolicy", body);
    }

    /** Whether this account holds the entry role itself and without a condition, as everybody with access to Kronos does. */
    public static boolean admits(JsonNode policy, String email) {
        return read(policy, Set.of(), List.of()).members().contains(USER + email);
    }

    /** Adds and removes addresses, which the caller has checked: lower case, no administrator, allowed domain. */
    static Edit change(JsonNode original, Collection<String> add, Collection<String> remove) {
        ObjectNode policy = (ObjectNode) original.deepCopy();
        Map<String, Kind> outcomes = new LinkedHashMap<>();
        ArrayNode bindings = policy.has("bindings") ? (ArrayNode) policy.get("bindings") : null;
        ObjectNode entry = bindings == null ? null : entryBinding(bindings);
        Set<String> conditional = conditionalUsers(bindings);
        boolean changed = false;
        for (String email : remove) {
            if (entry != null && removeMember(entry, email)) {
                outcomes.put(email, Kind.REMOVED);
                changed = true;
            } else {
                outcomes.put(email, conditional.contains(email) ? Kind.OUTSIDE_KRONOS : Kind.NOT_PRESENT);
            }
        }
        for (String email : add) {
            if (entry != null && hasMember(entry, email)) {
                outcomes.put(email, Kind.ALREADY_PRESENT);
                continue;
            }
            if (entry == null) {
                if (bindings == null) {
                    bindings = policy.putArray("bindings");
                }
                entry = bindings.addObject();
                entry.put("role", ENTRY_ROLE);
                entry.putArray("members");
            }
            ((ArrayNode) entry.get("members")).add(USER + email);
            outcomes.put(email, Kind.ADDED);
            changed = true;
        }
        if (entry != null && entry.path("members").isEmpty()) {
            for (int i = 0; i < bindings.size(); i++) {
                if (bindings.get(i) == entry) {
                    bindings.remove(i);
                    break;
                }
            }
        }
        return new Edit(policy, outcomes, changed);
    }

    static Reading read(JsonNode policy, Set<String> admins, List<String> domains) {
        Set<String> participants = new TreeSet<>();
        Set<String> outside = new TreeSet<>();
        Set<String> otherRoles = new TreeSet<>();
        Set<String> members = new TreeSet<>();
        for (JsonNode binding : policy.path("bindings")) {
            String role = binding.path("role").asString("");
            if (!ENTRY_ROLE.equals(role)) {
                if (!role.endsWith(LAUNCHER_ROLE)) {
                    otherRoles.add(role);
                }
                continue;
            }
            boolean conditional = binding.has("condition");
            for (JsonNode node : binding.path("members")) {
                String member = node.asString("");
                members.add(member.toLowerCase(Locale.ROOT) + (conditional ? " (conditional)" : ""));
                String email = member.startsWith(USER) ? member.substring(USER.length()).toLowerCase(Locale.ROOT) : null;
                if (email != null && admins.contains(email)) {
                    continue;
                }
                if (!conditional && email != null && inDomains(email, domains)) {
                    participants.add(email);
                } else {
                    outside.add(member + (conditional ? " (conditional)" : ""));
                }
            }
        }
        return new Reading(List.copyOf(participants), List.copyOf(outside), List.copyOf(otherRoles), members);
    }

    static boolean inDomains(String email, List<String> domains) {
        int at = email.lastIndexOf('@');
        return at > 0 && domains.contains(email.substring(at + 1));
    }

    private static ObjectNode entryBinding(ArrayNode bindings) {
        for (JsonNode binding : bindings) {
            if (ENTRY_ROLE.equals(binding.path("role").asString("")) && !binding.has("condition")
                    && binding.path("members").isArray()) {
                return (ObjectNode) binding;
            }
        }
        return null;
    }

    private static Set<String> conditionalUsers(ArrayNode bindings) {
        Set<String> users = new TreeSet<>();
        if (bindings == null) {
            return users;
        }
        for (JsonNode binding : bindings) {
            if (ENTRY_ROLE.equals(binding.path("role").asString("")) && binding.has("condition")) {
                for (JsonNode member : binding.path("members")) {
                    String text = member.asString("");
                    if (text.startsWith(USER)) {
                        users.add(text.substring(USER.length()).toLowerCase(Locale.ROOT));
                    }
                }
            }
        }
        return users;
    }

    private static boolean hasMember(ObjectNode binding, String email) {
        for (JsonNode member : binding.path("members")) {
            if ((USER + email).equalsIgnoreCase(member.asString(""))) {
                return true;
            }
        }
        return false;
    }

    private static boolean removeMember(ObjectNode binding, String email) {
        ArrayNode members = (ArrayNode) binding.get("members");
        List<Integer> found = new ArrayList<>();
        for (int i = 0; i < members.size(); i++) {
            if ((USER + email).equalsIgnoreCase(members.get(i).asString(""))) {
                found.add(i);
            }
        }
        for (int i = found.size() - 1; i >= 0; i--) {
            members.remove((int) found.get(i));
        }
        return !found.isEmpty();
    }
}
