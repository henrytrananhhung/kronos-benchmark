package com.kronos.benchmark.worker.monitoring;

import java.util.List;
import java.util.Set;

/**
 * Who may enter, as {@link IapPolicy} read it.
 *
 * @param participants accounts with the entry role of their own, in the allowed domains, without administrators
 * @param outside      other holders of the entry role, as Google names them; conditional ones marked
 * @param otherRoles   every other role on the policy, except the one of the launcher of Kronos
 * @param members      every holder of the entry role, to tell what changed between two readings
 */
record PolicyReading(List<String> participants, List<String> outside, List<String> otherRoles, Set<String> members) {
}
