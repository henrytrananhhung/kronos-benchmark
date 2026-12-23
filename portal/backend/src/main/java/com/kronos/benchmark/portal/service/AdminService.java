package com.kronos.benchmark.portal.service;

import com.kronos.benchmark.core.model.access.AccessAuditEntry;
import com.kronos.benchmark.core.model.access.AccessChangeRequest;
import com.kronos.benchmark.core.model.access.AccessChangeResult;
import com.kronos.benchmark.core.model.access.ParticipantSnapshot;
import com.kronos.benchmark.portal.config.PortalProperties;
import com.kronos.benchmark.portal.config.PortalProperties.AuthMode;
import com.kronos.benchmark.portal.dto.request.ParticipantChangeRequest;
import com.kronos.benchmark.portal.dto.response.AccessChangeResponse;
import com.kronos.benchmark.portal.dto.response.AdminAccessResponse;
import com.kronos.benchmark.portal.dto.response.AdminAccessResponse.Participant;
import com.kronos.benchmark.portal.dto.response.AdminAccessResponse.Policy;
import com.kronos.benchmark.portal.dto.response.AdminAccessResponse.Source;
import com.kronos.benchmark.portal.dto.response.AdminAccessResponse.Status;
import com.kronos.benchmark.portal.dto.response.AuditLine;
import com.kronos.benchmark.portal.exception.PortalException;
import com.kronos.benchmark.portal.model.AuditEntry;
import com.kronos.benchmark.portal.repository.AccessRepository;
import com.kronos.benchmark.portal.repository.AuditRepository;
import com.kronos.benchmark.portal.repository.ParticipantDirectory;
import com.kronos.benchmark.portal.repository.ParticipantDirectory.Freshness;
import com.kronos.benchmark.portal.security.CurrentUser;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * What only administrators do on the access page: see who may enter, and ask the monitor to add or remove participants
 * in the IAP policy (decision 107). The portal never talks to Google; it writes a request and shows the answer.
 */
@Service
public class AdminService {

    /** IAP may refuse a new participant for a few minutes after the change. */
    static final Duration PROPAGATION = Duration.ofMinutes(10);
    private static final int RECENT = 10;
    private static final int MOST_LINES = 1000;
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9-]{1,64}");
    private static final Pattern EMAIL = Pattern.compile("[a-z0-9._%+-]+@[a-z0-9-]+(\\.[a-z0-9-]+)+");
    private static final DateTimeFormatter ID_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
            .withZone(ZoneOffset.UTC);

    private final AuthMode mode;
    private final AccessRepository access;
    private final ParticipantDirectory directory;
    private final AuditRepository audit;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    AdminService(PortalProperties properties, AccessRepository access, ParticipantDirectory directory,
            AuditRepository audit, Clock clock) {
        this.mode = properties.auth().mode();
        this.access = access;
        this.directory = directory;
        this.audit = audit;
        this.clock = clock;
    }

    public AdminAccessResponse access(CurrentUser user) {
        requireAdmin(user);
        if (mode == AuthMode.LOCAL) {
            return new AdminAccessResponse(mode, null, List.of(), null, List.of(), List.of(), List.of(), false,
                    "Without Google sign-in there are no participants: the one person on this computer administers"
                            + " Kronos");
        }
        directory.forgetAnswered();
        Instant now = clock.instant();
        ParticipantSnapshot snapshot = directory.snapshot().orElse(null);
        Freshness freshness = directory.freshness(now);
        List<AccessChangeRequest> pending = directory.pending();
        List<AccessChangeResult> recent = directory.results(RECENT);
        Policy policy = snapshot == null ? null : new Policy(snapshot.readAt(), freshness,
                directory.heartbeat().orElse(null), snapshot.changesEnabled(), snapshot.domains(), snapshot.outside(),
                snapshot.otherRoles(), snapshot.changedOutsideAt());
        AccessRepository.Access current = access.load();
        String whyNot = whyNot(current, snapshot, freshness);
        List<Participant> people = current.listsParticipants()
                ? current.participants().stream().sorted().map(email -> new Participant(email, Status.GRANTED, null))
                        .toList()
                : participants(snapshot, pending, recent, now);
        return new AdminAccessResponse(mode, current.listsParticipants() ? Source.ACCESS_FILE : Source.IAP_POLICY,
                current.admins().stream().sorted().toList(), policy, people, pending, recent, whyNot == null, whyNot);
    }

    /** Writes a request for the monitor. Nothing is changed before the monitor answers. */
    public AccessChangeResponse change(ParticipantChangeRequest change, CurrentUser user) {
        requireAdmin(user);
        if (mode == AuthMode.LOCAL) {
            throw PortalException.conflict("NOT_AVAILABLE_LOCALLY",
                    "Participants exist only in a shared deployment with Google sign-in");
        }
        List<String> add = addresses(change.add());
        List<String> remove = addresses(change.remove());
        int size = add.size() + remove.size();
        if (size == 0 || size > AccessChangeRequest.MOST) {
            throw PortalException.invalid("INVALID_CHANGE",
                    "Name at least one and at most " + AccessChangeRequest.MOST + " addresses");
        }
        AccessRepository.Access current = access.load();
        String whyNot = whyNot(current, directory.snapshot().orElse(null), directory.freshness(clock.instant()));
        if (current.listsParticipants()) {
            throw PortalException.conflict("PARTICIPANTS_IN_ACCESS_FILE", whyNot);
        }
        if (whyNot != null) {
            throw directory.snapshot().map(ParticipantSnapshot::changesEnabled).orElse(true)
                    ? PortalException.unavailable("ACCESS_STATE_STALE", whyNot)
                    : PortalException.conflict("ACCESS_CHANGES_DISABLED", whyNot);
        }
        Instant now = clock.instant();
        byte[] suffix = new byte[3];
        random.nextBytes(suffix);
        String id = ID_TIME.format(now) + "-" + HexFormat.of().formatHex(suffix);
        AccessChangeRequest request = new AccessChangeRequest(id, user.email(), now, add, remove);
        audit.append(new AuditEntry(now, user.email(), "PARTICIPANT_CHANGE_REQUESTED", null, null,
                listed("add", add, "remove", remove)));
        directory.submit(request);
        return new AccessChangeResponse(id, request, null);
    }

    public AccessChangeResponse change(String id, CurrentUser user) {
        requireAdmin(user);
        if (!ID.matcher(id).matches()) {
            throw PortalException.notFound("The change " + id);
        }
        AccessChangeResult result = directory.result(id).orElse(null);
        AccessChangeRequest request = directory.request(id).orElse(null);
        if (result == null && request == null) {
            throw PortalException.notFound("The change " + id);
        }
        return new AccessChangeResponse(id, request, result);
    }

    /**
     * The audit of the portal and of the monitor together, newest first.
     *
     * @param days   how far back, 1 to 366
     * @param actor  only this person's lines, or null
     * @param action only lines whose action contains this, or null
     */
    public List<AuditLine> audit(int days, String actor, String action, CurrentUser user) {
        requireAdmin(user);
        Instant now = clock.instant();
        Instant from = now.minus(Duration.ofDays(Math.max(1, Math.min(days, 366))));
        List<AuditLine> lines = new ArrayList<>();
        for (YearMonth month = YearMonth.from(from.atZone(ZoneOffset.UTC));
                !month.isAfter(YearMonth.from(now.atZone(ZoneOffset.UTC))); month = month.plusMonths(1)) {
            audit.read(month).stream().map(AdminService::line).forEach(lines::add);
            directory.audit(month).stream().map(AdminService::line).forEach(lines::add);
        }
        String who = actor == null || actor.isBlank() ? null : actor.trim().toLowerCase(Locale.ROOT);
        String what = action == null || action.isBlank() ? null : action.trim().toUpperCase(Locale.ROOT);
        return lines.stream().filter(line -> line.at() != null && !line.at().isBefore(from))
                .filter(line -> who == null || who.equals(line.actor()))
                .filter(line -> what == null || line.action() != null && line.action().contains(what))
                .sorted(Comparator.comparing(AuditLine::at).reversed()).limit(MOST_LINES).toList();
    }

    /**
     * Administrators decide nothing that depends on who may enter while the list of participants is older than five
     * minutes: approvals, and changes of participants. Only in a shared deployment.
     */
    public void requireFreshParticipants() {
        if (mode == AuthMode.IAP && !access.load().listsParticipants()
                && directory.freshness(clock.instant()) != Freshness.FRESH) {
            throw PortalException.unavailable("ACCESS_STATE_STALE", "The list of participants is older than "
                    + ParticipantDirectory.FRESH.toMinutes() + " minutes, so Kronos cannot confirm who may use it."
                    + " Look at Admin → Access, and try again when the monitor has read the policy");
        }
    }

    private String whyNot(AccessRepository.Access current, ParticipantSnapshot snapshot, Freshness freshness) {
        if (current.listsParticipants()) {
            return "Participants still come from access.json, as in older versions, and cannot be changed here until"
                    + " the deployment switches to the IAP policy with kronosctl participants-from-iam. "
                    + agreement(current.participants(), snapshot, freshness);
        }
        if (snapshot == null) {
            return "The monitor has not read the participants from Google Cloud yet";
        }
        if (!snapshot.changesEnabled()) {
            return "This deployment only lists participants (KRONOS_ACCESS_CHANGES is not enabled). Change them in the"
                    + " Google Cloud console or the deployment's infrastructure code";
        }
        if (freshness != Freshness.FRESH) {
            return "The list of participants is older than " + ParticipantDirectory.FRESH.toMinutes()
                    + " minutes: the monitor may be stopped. Changes wait until it has read the policy again";
        }
        return null;
    }

    /** Whether the switch would keep everybody's access: what the monitor read compared with access.json. */
    private static String agreement(Set<String> listed, ParticipantSnapshot snapshot, Freshness freshness) {
        if (snapshot == null) {
            return "The monitor has not read the IAP policy yet, so the switch is not possible.";
        }
        Set<String> read = Set.copyOf(snapshot.participants());
        List<String> missing = listed.stream().filter(email -> !read.contains(email)).sorted().toList();
        List<String> extra = read.stream().filter(email -> !listed.contains(email)).sorted().toList();
        if (missing.isEmpty() && extra.isEmpty()) {
            return freshness == Freshness.FRESH ? "The monitor read the same participants from Google Cloud."
                    : "The monitor's last reading agrees, but it is older than " + ParticipantDirectory.FRESH.toMinutes()
                            + " minutes, so the switch is not possible now.";
        }
        return "The monitor read different participants from Google Cloud, so the switch is not possible: "
                + (missing.isEmpty() ? "" : "not in the IAP policy: " + String.join(", ", missing)
                        + (extra.isEmpty() ? "" : "; "))
                + (extra.isEmpty() ? "" : "in the IAP policy only: " + String.join(", ", extra)) + ".";
    }

    private static List<Participant> participants(ParticipantSnapshot snapshot, List<AccessChangeRequest> pending,
            List<AccessChangeResult> recent, Instant now) {
        Map<String, Participant> people = new TreeMap<>();
        Set<String> removing = new LinkedHashSet<>();
        pending.forEach(request -> removing.addAll(request.remove()));
        Map<String, Instant> added = new TreeMap<>();
        for (AccessChangeResult result : recent) {
            if (result.finishedAt() != null && result.finishedAt().plus(PROPAGATION).isAfter(now)) {
                result.outcomes().stream().filter(outcome -> outcome.kind() == AccessChangeResult.Kind.ADDED)
                        .forEach(outcome -> added.putIfAbsent(outcome.email(), result.finishedAt()));
            }
        }
        if (snapshot != null) {
            for (String email : snapshot.participants()) {
                people.put(email, new Participant(email, removing.contains(email) ? Status.REMOVING : Status.GRANTED,
                        added.get(email)));
            }
        }
        pending.stream().flatMap(request -> request.add().stream()).filter(email -> !people.containsKey(email))
                .forEach(email -> people.put(email, new Participant(email, Status.ADDING, null)));
        return List.copyOf(people.values());
    }

    private static List<String> addresses(List<String> raw) {
        Set<String> clean = new LinkedHashSet<>();
        for (String text : raw) {
            String email = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
            if (!EMAIL.matcher(email).matches()) {
                throw PortalException.invalid("INVALID_ADDRESS", "Not a Google account: " + text);
            }
            clean.add(email);
        }
        return List.copyOf(clean);
    }

    /** "add: a, b; remove: c", leaving out an empty part. */
    private static String listed(String first, List<String> firstItems, String second, List<String> secondItems) {
        List<String> parts = new ArrayList<>();
        if (!firstItems.isEmpty()) {
            parts.add(first + ": " + String.join(", ", firstItems));
        }
        if (!secondItems.isEmpty()) {
            parts.add(second + ": " + String.join(", ", secondItems));
        }
        return String.join("; ", parts);
    }

    private static AuditLine line(AuditEntry entry) {
        return new AuditLine(entry.at(), "PORTAL", entry.actor(), entry.action(), entry.applicationId(),
                entry.subject(), entry.detail());
    }

    private static AuditLine line(AccessAuditEntry entry) {
        return new AuditLine(entry.at(), "MONITOR", entry.actor(), entry.action(), null, entry.subject(),
                entry.detail());
    }

    private static void requireAdmin(CurrentUser user) {
        if (!user.admin()) {
            throw PortalException.forbidden("Only an administrator of Kronos can do this");
        }
    }
}
