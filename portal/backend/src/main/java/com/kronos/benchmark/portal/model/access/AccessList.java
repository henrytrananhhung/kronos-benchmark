package com.kronos.benchmark.portal.model.access;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Who administers Kronos, and the optional limit of runs, as {@code access.json} says.
 *
 * @param admins        Google accounts in lower case
 * @param participants  the list of older versions, without administrators, while the file still has it; null once
 *                      participants come from the IAP policy
 * @param maxRunsPerDay how many benchmarks a participant may start within 24 hours. Null, the default: no limit
 */
public record AccessList(Set<String> admins, Set<String> participants, Integer maxRunsPerDay) {

    public static final AccessList NOBODY = new AccessList(Set.of(), null, null);

    /** Takes the values as the file has them. Both lists can be missing there. */
    public static AccessList of(List<String> adminList, List<String> participantList, Integer maxRunsPerDay) {
        Set<String> admins = emails(adminList);
        Set<String> participants = participantList == null ? null : emails(participantList)
                .stream().filter(email -> !admins.contains(email)).collect(Collectors.toUnmodifiableSet());
        return new AccessList(admins, participants, maxRunsPerDay);
    }

    /** True until the switch: participants come from this file, and nobody changes the IAP policy through Kronos. */
    public boolean listsParticipants() {
        return participants != null;
    }

    private static Set<String> emails(List<String> list) {
        return list == null ? Set.of() : list.stream()
                .filter(email -> email != null && !email.isBlank())
                .map(email -> email.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    public boolean isAdmin(String email) {
        return admins.contains(email);
    }
}
