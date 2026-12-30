package com.kronos.benchmark.worker.monitoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.model.access.AccessChangeKind;
import com.kronos.benchmark.core.model.access.AccessChangeRequest;
import com.kronos.benchmark.core.model.access.AccessChangeResult;
import com.kronos.benchmark.core.model.access.AccessChangeResult.Outcome;
import com.kronos.benchmark.core.model.access.AccessChangeResult.Refusal;
import com.kronos.benchmark.core.model.access.ParticipantSnapshot;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

class ParticipantAccessTest {

    private static final String RESOURCE = "projects/979/iap_web/compute/services/1947";
    private static final String ADMIN = "admin@corp.example";
    private static final String ENTRY = IapPolicy.ENTRY_ROLE;

    @TempDir
    private Path root;
    private DataLayout data;
    private Path accessFile;
    private final FakeGoogle google = new FakeGoogle();
    private final MovingClock clock = new MovingClock();
    private int requests;

    private static final class MovingClock extends Clock {
        private Instant now = Instant.parse("2026-12-23T09:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @BeforeEach
    void setUp() throws IOException {
        data = new DataLayout(root.resolve("data"));
        accessFile = root.resolve("access.json");
        Files.writeString(accessFile, "{\"admins\": [\"Admin@corp.example\"], \"maxRunsPerDay\": 3}");
        google.changePolicy(policy -> {
            ArrayNode bindings = policy.putArray("bindings");
            ObjectNode admin = bindings.addObject().put("role", "roles/iap.admin");
            admin.putArray("members").add("user:boss@corp.example");
            ObjectNode entry = bindings.addObject().put("role", ENTRY);
            entry.putArray("members").add("user:" + ADMIN).add("user:ben@corp.example").add("group:team@corp.example");
            policy.putArray("auditConfigs").addObject().put("service", "iap.googleapis.com");
        });
    }

    @AfterEach
    void tearDown() {
        google.close();
    }

    private ParticipantAccess access(boolean changes) {
        return new ParticipantAccess(data, new GoogleClient(google.addresses(), Duration.ZERO), clock,
                new ParticipantAccessSettings(RESOURCE, List.of("corp.example"), changes, accessFile), Duration.ZERO);
    }

    private String request(String actor, List<String> add, List<String> remove) {
        String id = "20261223-090000-" + ++requests;
        JsonFiles.write(data.accessRequest(id), new AccessChangeRequest(id, actor, clock.instant(), add, remove));
        return id;
    }

    private AccessChangeResult result(String id) {
        return JsonFiles.read(data.accessChange(id), AccessChangeResult.class);
    }

    private ParticipantSnapshot snapshot() {
        return JsonFiles.read(data.participants(), ParticipantSnapshot.class);
    }

    private List<String> entryMembers() {
        for (JsonNode binding : google.policy.path("bindings")) {
            if (ENTRY.equals(binding.path("role").asString()) && !binding.has("condition")) {
                return binding.path("members").valueStream().map(JsonNode::asString).toList();
            }
        }
        return List.of();
    }

    private List<String> audit() throws IOException {
        Path file = data.accessAudit(YearMonth.of(2026, 12));
        return Files.exists(file) ? Files.readAllLines(file) : List.of();
    }

    @Test
    void listsParticipantsFromThePolicyAndSaysWhenItWasRead() {
        access(true).step();

        ParticipantSnapshot snapshot = snapshot();
        assertThat(snapshot.readAt()).isEqualTo(clock.instant());
        assertThat(snapshot.participants()).containsExactly("ben@corp.example");
        assertThat(snapshot.outside()).containsExactly("group:team@corp.example");
        assertThat(snapshot.otherRoles()).containsExactly("roles/iap.admin");
        assertThat(snapshot.domains()).containsExactly("corp.example");
        assertThat(JsonFiles.read(data.accessHeartbeat(), Heartbeat.class).updatedAt()).isEqualTo(clock.instant());
        assertThat(google.asked).allMatch(address -> address.contains("/v1/" + RESOURCE + ":getIamPolicy"));
    }

    @Test
    void addsAndRemovesParticipantsAndKeepsEveryOtherMemberBindingAndSetting() throws IOException {
        ParticipantAccess access = access(true);
        access.step();
        JsonNode before = google.policy.deepCopy();
        String id = request(ADMIN, List.of("Carl@corp.example", "dora@corp.example"), List.of("ben@corp.example"));

        access.step();

        assertThat(result(id).refusal()).isNull();
        assertThat(result(id).outcomes()).containsExactly(new Outcome("carl@corp.example", AccessChangeKind.ADDED, null),
                new Outcome("dora@corp.example", AccessChangeKind.ADDED, null),
                new Outcome("ben@corp.example", AccessChangeKind.REMOVED, null));
        assertThat(entryMembers()).containsExactly("user:" + ADMIN, "group:team@corp.example", "user:carl@corp.example",
                "user:dora@corp.example");
        assertThat(google.policy.get("bindings").get(0)).isEqualTo(before.get("bindings").get(0));
        assertThat(google.policy.get("auditConfigs")).isEqualTo(before.get("auditConfigs"));
        assertThat(google.written).hasSize(1);
        assertThat(snapshot().participants()).containsExactly("carl@corp.example", "dora@corp.example");
        assertThat(snapshot().changedOutsideAt()).isNull();
        assertThat(audit()).hasSize(3).allMatch(line -> line.contains("\"actor\":\"" + ADMIN + "\""))
                .anyMatch(line -> line.contains("PARTICIPANT_REMOVED") && line.contains("ben@corp.example"));
    }

    @Test
    void neverChangesAnAdministratorOrAnAccountOutsideTheAllowedDomainsAndChangesNothingTwice() {
        ParticipantAccess access = access(true);
        String id = request(ADMIN, List.of("guest@other.example", "ben@corp.example"), List.of(ADMIN));

        access.step();

        assertThat(result(id).outcomes()).containsExactly(
                new Outcome("guest@other.example", AccessChangeKind.DOMAIN_NOT_ALLOWED, null),
                new Outcome("ben@corp.example", AccessChangeKind.ALREADY_PRESENT, null),
                new Outcome(ADMIN, AccessChangeKind.IS_ADMIN, null));
        assertThat(entryMembers()).contains("user:" + ADMIN);
        assertThat(google.written).isEmpty();
    }

    @Test
    void refusesOldRequestsRequestsOfOthersAndChangesWhenTheyAreSwitchedOff() {
        String old = request(ADMIN, List.of("carl@corp.example"), List.of());
        clock.advance(Duration.ofMinutes(11));
        String other = request("ben@corp.example", List.of("carl@corp.example"), List.of());
        access(true).step();
        String disabled = request(ADMIN, List.of("carl@corp.example"), List.of());
        access(false).step();

        assertThat(result(old).refusal()).isEqualTo(Refusal.EXPIRED);
        assertThat(result(other).refusal()).isEqualTo(Refusal.NOT_ADMIN);
        assertThat(result(disabled).refusal()).isEqualTo(Refusal.CHANGES_DISABLED);
        assertThat(google.written).isEmpty();
        assertThat(snapshot().changesEnabled()).isFalse();
        assertThat(snapshot().participants()).containsExactly("ben@corp.example");
    }

    @Test
    void readsAgainAndRetriesWhenSomebodyChangesThePolicyAtTheSameTime() throws IOException {
        ParticipantAccess access = access(true);
        access.step();
        AtomicBoolean once = new AtomicBoolean();
        google.whenAsked = () -> {
            if (google.asked.getLast().contains(":setIamPolicy") && once.compareAndSet(false, true)) {
                google.changePolicy(policy -> ((ArrayNode) policy.get("bindings").get(1).get("members"))
                        .add("user:eve@corp.example"));
            }
        };
        String id = request(ADMIN, List.of("carl@corp.example"), List.of());

        access.step();

        assertThat(result(id).outcomes()).containsExactly(new Outcome("carl@corp.example", AccessChangeKind.ADDED, null));
        assertThat(entryMembers()).contains("user:eve@corp.example", "user:carl@corp.example");
        assertThat(audit()).filteredOn(line -> line.contains("CHANGED_OUTSIDE_KRONOS")).singleElement()
                .satisfies(line -> assertThat(line).contains("added: user:eve@corp.example"));
        assertThat(snapshot().changedOutsideAt()).isNotNull();
    }

    @Test
    void givesUpAfterFiveConflictsAndChangesNothing() {
        google.answerFirst(":setIamPolicy", 409, "{\"error\":{\"message\":\"There were concurrent policy changes.\"}}", 5);
        String id = request(ADMIN, List.of("carl@corp.example"), List.of());

        access(true).step();

        assertThat(result(id).outcomes()).singleElement()
                .satisfies(outcome -> assertThat(outcome.kind()).isEqualTo(AccessChangeKind.REFUSED))
                .satisfies(outcome -> assertThat(outcome.reason()).contains("kept changing"));
        assertThat(entryMembers()).doesNotContain("user:carl@corp.example");
    }

    @Test
    void appliesTheOthersWhenGoogleRefusesOneUnknownAccount() throws IOException {
        google.unknownAccounts.add("user:nobody@corp.example");
        String id = request(ADMIN, List.of("carl@corp.example", "nobody@corp.example"), List.of());

        access(true).step();

        assertThat(result(id).outcomes()).containsExactly(new Outcome("carl@corp.example", AccessChangeKind.ADDED, null),
                new Outcome("nobody@corp.example", AccessChangeKind.REFUSED, "User nobody@corp.example does not exist."));
        assertThat(entryMembers()).contains("user:carl@corp.example").doesNotContain("user:nobody@corp.example");
        assertThat(audit()).as("its own changes are never reported as outside")
                .noneMatch(line -> line.contains("CHANGED_OUTSIDE_KRONOS"));
    }

    @Test
    void recordsAChangeOfThePolicyThatKronosDidNotMake() throws IOException {
        ParticipantAccess access = access(true);
        access.step();
        google.changePolicy(policy -> ((ArrayNode) policy.get("bindings").get(1).get("members"))
                .add("user:mallory@corp.example"));
        clock.advance(Duration.ofSeconds(30));
        access.step();
        assertThat(snapshot().changedOutsideAt()).isNull();

        clock.advance(Duration.ofSeconds(30));
        access.step();

        assertThat(snapshot().changedOutsideAt()).isEqualTo(clock.instant());
        assertThat(snapshot().participants()).contains("mallory@corp.example");
        assertThat(audit()).singleElement().satisfies(line -> assertThat(line).contains("CHANGED_OUTSIDE_KRONOS")
                .contains("added: user:mallory@corp.example").doesNotContain("removed"));
    }

    @Test
    void keepsItsSignOfLifeAndLeavesTheLastSnapshotWhenGoogleRefusesToAnswer() {
        ParticipantAccess access = access(true);
        access.step();
        Instant read = snapshot().readAt();
        google.answerFirst(":getIamPolicy", 403, "{\"error\":{\"message\":\"Permission denied\"}}", 10);
        clock.advance(Duration.ofMinutes(2));
        String id = request(ADMIN, List.of("carl@corp.example"), List.of());

        access.step();

        assertThat(JsonFiles.read(data.accessHeartbeat(), Heartbeat.class).updatedAt()).isEqualTo(clock.instant());
        assertThat(snapshot().readAt()).isEqualTo(read);
        assertThat(result(id).outcomes()).singleElement()
                .satisfies(outcome -> assertThat(outcome.reason()).isEqualTo("Permission denied"));
    }

    @Test
    void changesNothingWhileTheAccessFileStillListsTheParticipantsOfOlderVersions() throws IOException {
        Files.writeString(accessFile, "{\"admins\": [\"admin@corp.example\"], \"participants\": [\"ben@corp.example\"]}");
        String id = request(ADMIN, List.of("carl@corp.example"), List.of("ben@corp.example"));

        access(true).step();

        assertThat(result(id).refusal()).isEqualTo(Refusal.PARTICIPANTS_IN_ACCESS_FILE);
        assertThat(google.written).isEmpty();
        assertThat(entryMembers()).contains("user:ben@corp.example").doesNotContain("user:carl@corp.example");
        assertThat(snapshot().participants()).containsExactly("ben@corp.example");
    }

    @Test
    void answersAnUnreadableRequestInsteadOfTryingItForever() throws IOException {
        Files.createDirectories(data.accessRequests());
        Files.writeString(data.accessRequest("20261223-090000-x"), "{not json");

        access(true).step();

        assertThat(result("20261223-090000-x").refusal()).isEqualTo(Refusal.INVALID);
    }

    @Test
    void readsNoSettingsWithoutResourceOrDomainAndRefusesAnotherKindOfResource() {
        assertThat(ParticipantAccessSettings.from(Map.of("KRONOS_IAP_RESOURCE", RESOURCE))).isEmpty();
        assertThat(ParticipantAccessSettings.from(Map.of(
                "KRONOS_IAP_RESOURCE", RESOURCE, "KRONOS_PARTICIPANT_DOMAINS", "Corp.example, ")).orElseThrow())
                .satisfies(settings -> assertThat(settings.domains()).containsExactly("corp.example"))
                .satisfies(settings -> assertThat(settings.changesEnabled()).isFalse());
        assertThatThrownBy(() -> ParticipantAccessSettings.from(Map.of(
                "KRONOS_IAP_RESOURCE", "projects/979/iap_web/appengine-x/services/1", "KRONOS_PARTICIPANT_DOMAINS", "corp.example")))
                .hasMessageContaining("KRONOS_IAP_RESOURCE");
    }
}
