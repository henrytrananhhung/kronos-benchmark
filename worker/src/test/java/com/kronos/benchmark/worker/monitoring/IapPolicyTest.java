package com.kronos.benchmark.worker.monitoring;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.access.AccessChangeKind;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class IapPolicyTest {

    private static final String ENTRY = IapPolicy.ENTRY_ROLE;
    private static final JsonNode POLICY = JsonMappers.standard().readTree("""
            {"version": 3, "etag": "BwY1",
             "auditConfigs": [{"service": "iap.googleapis.com", "auditLogConfigs": [{"logType": "DATA_READ"}]}],
             "bindings": [
               {"role": "roles/iap.admin", "members": ["user:boss@corp.example"]},
               {"role": "%1$s", "members": ["user:admin@corp.example", "user:Ben@corp.example", "group:team@corp.example",
                                            "user:guest@other.example"]},
               {"role": "%1$s", "members": ["user:temp@corp.example"],
                "condition": {"title": "until-friday", "expression": "request.time < timestamp('2027-01-01T00:00:00Z')"}}
             ]}
            """.formatted(ENTRY));

    @Test
    void changesOnlyUserMembersOfTheUnconditionalEntryBindingAndKeepsEverythingElseExactly() {
        PolicyEdit edit = IapPolicy.change(POLICY, List.of("carl@corp.example"), List.of("ben@corp.example"));

        assertThat(edit.changed()).isTrue();
        assertThat(edit.outcomes()).containsExactly(Map.entry("ben@corp.example", AccessChangeKind.REMOVED),
                Map.entry("carl@corp.example", AccessChangeKind.ADDED));
        JsonNode changed = edit.policy();
        assertThat(changed.get("version")).isEqualTo(POLICY.get("version"));
        assertThat(changed.get("etag")).isEqualTo(POLICY.get("etag"));
        assertThat(changed.get("auditConfigs")).isEqualTo(POLICY.get("auditConfigs"));
        assertThat(changed.get("bindings").get(0)).isEqualTo(POLICY.get("bindings").get(0));
        assertThat(changed.get("bindings").get(2)).isEqualTo(POLICY.get("bindings").get(2));
        assertThat(changed.get("bindings").get(1).get("members").valueStream().map(JsonNode::asString).toList())
                .containsExactly("user:admin@corp.example", "group:team@corp.example", "user:guest@other.example",
                        "user:carl@corp.example");
        assertThat(POLICY.get("bindings").get(1).get("members")).hasSize(4);
    }

    @Test
    void changesNothingThatIsAlreadySoAndTellsAConditionalGrantApart() {
        PolicyEdit edit = IapPolicy.change(POLICY, List.of("ben@corp.example"),
                List.of("nobody@corp.example", "temp@corp.example"));

        assertThat(edit.changed()).isFalse();
        assertThat(edit.outcomes()).containsEntry("ben@corp.example", AccessChangeKind.ALREADY_PRESENT)
                .containsEntry("nobody@corp.example", AccessChangeKind.NOT_PRESENT)
                .containsEntry("temp@corp.example", AccessChangeKind.OUTSIDE_KRONOS);
        assertThat(edit.policy()).isEqualTo(POLICY);
    }

    @Test
    void createsTheEntryBindingWhenNoneIsThereAndRemovesItWhenItBecomesEmpty() {
        JsonNode empty = JsonMappers.standard().readTree("{\"etag\": \"BwY1\"}");

        PolicyEdit added = IapPolicy.change(empty, List.of("carl@corp.example"), List.of());
        assertThat(added.policy().get("bindings").get(0).get("role").asString()).isEqualTo(ENTRY);
        PolicyEdit removed = IapPolicy.change(added.policy(), List.of(), List.of("carl@corp.example"));

        assertThat(removed.policy().get("bindings")).isEmpty();
    }

    @Test
    void admitsOnlyAccountsThatHoldTheEntryRoleThemselvesAndWithoutACondition() {
        assertThat(List.of("admin@corp.example", "ben@corp.example", "guest@other.example"))
                .allMatch(email -> IapPolicy.admits(POLICY, email));
        assertThat(List.of("boss@corp.example", "temp@corp.example", "team@corp.example", "", "nobody@corp.example"))
                .noneMatch(email -> IapPolicy.admits(POLICY, email));
        assertThat(IapPolicy.admits(JsonMappers.standard().readTree("{}"), "ben@corp.example")).isFalse();
    }

    @Test
    void doesNotNameTheRoleOfTheLauncherAsSetOutsideKronos() {
        JsonNode policy = JsonMappers.standard().readTree("""
                {"bindings": [{"role": "projects/kronos/roles/kronosLauncher", "members": ["serviceAccount:launcher@x"]},
                              {"role": "projects/kronos/roles/other", "members": ["user:ben@corp.example"]}]}
                """);

        assertThat(IapPolicy.read(policy, Set.of(), List.of()).otherRoles())
                .containsExactly("projects/kronos/roles/other");
    }

    @Test
    void readsParticipantsWithoutAdministratorsAndNamesEveryOtherHolder() {
        PolicyReading reading = IapPolicy.read(POLICY, Set.of("admin@corp.example"), List.of("corp.example"));

        assertThat(reading.participants()).containsExactly("ben@corp.example");
        assertThat(reading.outside()).containsExactly("group:team@corp.example", "user:guest@other.example",
                "user:temp@corp.example (conditional)");
        assertThat(reading.otherRoles()).containsExactly("roles/iap.admin");
    }
}
