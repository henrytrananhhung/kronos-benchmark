package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.evidence.AuditAccount;
import com.kronos.benchmark.core.model.evidence.AuditReservation;
import com.kronos.benchmark.core.model.evidence.AuditSection;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.Check.Rule;
import com.kronos.benchmark.worker.result.Check.Status;
import com.kronos.benchmark.worker.result.CheckGroup;
import com.kronos.benchmark.worker.result.EvidenceSource;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Who got which space, and whether the answers were true. */
final class ReservationVerifier {

    private static final Rule UNIQUE_SPACE = rule("unique-space", "No space is given to two users",
            "At most one user per space", EvidenceSource.BOTH);
    private static final Rule UNIQUE_USER = rule("unique-user", "No user or vehicle gets two spaces",
            "At most one space per user and vehicle", EvidenceSource.BOTH);
    private static final Rule CONFIRMED_STORED = rule("confirmed-stored", "Every confirmed reservation is stored",
            "Each confirmed user and space is in the audit", EvidenceSource.BOTH);
    private static final Rule EXPLAINED = rule("explained", "Every stored reservation was requested and not refused",
            "Each stored reservation belongs to a request that was confirmed, or whose outcome is unknown",
            EvidenceSource.BOTH);
    private static final Rule DETAILS = rule("details", "Reservations are for the right day and vehicle",
            "Booking date of the seed, and the vehicle of the user", EvidenceSource.PARTICIPANT_REPORTED);
    private static final Rule TRUE_REJECTIONS = rule("true-rejections", "Refusals are true",
            "\"Space taken\" only for reserved spaces, \"already has a space\" only for users with one",
            EvidenceSource.BOTH);
    private static final Rule EXPECTED_REJECTIONS = rule("expected-rejections",
            "Nobody is refused for a reason that should not occur",
            "No refusals because of money, opening time or other reasons", EvidenceSource.OBSERVED);
    private static final Rule BOARD = rule("board", "The parking board shows the stored reservations",
            "The same spaces are reserved on the board and in the audit", EvidenceSource.BOTH);
    private static final Rule ISOLATED = rule("isolated", "Nobody else used the spaces during the test",
            "No reservations outside this batch on the booking date", EvidenceSource.PARTICIPANT_REPORTED);
    private static final Rule ARRIVAL_ORDER = rule("first-come-first-served", "The first request gets the space",
            "Order of arrival decides", EvidenceSource.NONE);

    private final Evidence evidence;
    private final List<AuditReservation> stored;
    private final List<Attempt> confirmed;

    private ReservationVerifier(Evidence evidence) {
        this.evidence = evidence;
        this.stored = evidence.hasFacts() ? evidence.audit().reservations() : List.of();
        this.confirmed = evidence.of(ParkingBenchmark.RESERVE).filter(Attempt::succeeded).toList();
    }

    static List<Check> verify(Evidence evidence) {
        ReservationVerifier verifier = new ReservationVerifier(evidence);
        if (verifier.untouched()) {
            String actual = "Not part of this workload: no reservation was planned, and the audit has none";
            return List.of(
                    UNIQUE_SPACE.result(Status.NOT_APPLICABLE, actual),
                    UNIQUE_USER.result(Status.NOT_APPLICABLE, actual),
                    CONFIRMED_STORED.result(Status.NOT_APPLICABLE, actual),
                    EXPLAINED.result(Status.NOT_APPLICABLE, actual),
                    DETAILS.result(Status.NOT_APPLICABLE, actual),
                    TRUE_REJECTIONS.result(Status.NOT_APPLICABLE, actual),
                    verifier.expectedRejections(),
                    verifier.withFacts(BOARD, verifier::board),
                    verifier.withFacts(ISOLATED, verifier::isolated),
                    ARRIVAL_ORDER.result(Status.NOT_APPLICABLE, actual));
        }
        List<Check> checks = new ArrayList<>(List.of(
                verifier.uniqueSpace(),
                verifier.uniqueUser(),
                verifier.withFacts(CONFIRMED_STORED, verifier::confirmedStored),
                verifier.withFacts(EXPLAINED, verifier::explained),
                verifier.withFacts(DETAILS, verifier::details),
                verifier.withFacts(TRUE_REJECTIONS, verifier::trueRejections),
                verifier.expectedRejections()));
        if (evidence.workload().isRace()) {
            checks.add(verifier.withFacts(raceTotal(evidence.workload()), verifier::raceTotal));
        }
        checks.add(verifier.withFacts(BOARD, verifier::board));
        checks.add(verifier.withFacts(ISOLATED, verifier::isolated));
        checks.add(ARRIVAL_ORDER.result(Status.NOT_VERIFIED,
                "Cannot be seen from outside, because the network may change the order of requests"));
        return checks;
    }

    /**
     * The race expectation follows from its users and the 80 spaces: every space gets one winner while there are
     * enough users, and every other user a business refusal. 1,000 users give 80 and 920, 30 users give 30 and 0.
     */
    private static Rule raceTotal(Workload workload) {
        int winners = winners(workload);
        String description = winners == workload.spaces() ? "The race has exactly one winner per space"
                : "Every user of the race gets a space";
        return rule("race-total", description, winners + " successes, " + (workload.users() - winners)
                + " business refusals and " + winners + " stored reservations", EvidenceSource.BOTH);
    }

    private static int winners(Workload workload) {
        return Math.min(workload.users(), workload.spaces());
    }

    /** No reservation was planned, and the complete audit shows that none was made. */
    private boolean untouched() {
        return evidence.excludes(ParkingBenchmark.RESERVE) && evidence.hasFacts() && stored.isEmpty()
                && evidence.isComplete(AuditSection.RESERVATIONS);
    }

    private static Rule rule(String id, String description, String expected, EvidenceSource source) {
        return new Rule("reservation." + id, CheckGroup.RESERVATION, description, expected, source);
    }

    private Check withFacts(Rule rule, Function<Rule, Check> check) {
        return evidence.hasFacts() ? check.apply(rule) : rule.result(Status.INCOMPLETE, evidence.missingFacts());
    }

    /** A double booking is proven by the answers alone. Its absence needs the audit too. */
    private Check uniqueSpace() {
        Map<String, Set<String>> users = new TreeMap<>();
        confirmed.forEach(attempt ->
                users.computeIfAbsent(attempt.spaceId(), id -> new TreeSet<>()).add(attempt.userId()));
        stored.forEach(reservation ->
                users.computeIfAbsent(reservation.spaceId(), id -> new TreeSet<>()).add(reservation.userId()));
        List<String> offenders = users.entrySet().stream()
                .filter(entry -> entry.getValue().size() > 1)
                .map(entry -> "space " + entry.getKey() + ": users " + String.join(", ", entry.getValue()))
                .toList();
        return judgeUnique(UNIQUE_SPACE, users.size() + " spaces reserved", offenders,
                "Check that the space is locked, or has a unique constraint for space and day");
    }

    private Check uniqueUser() {
        Map<String, Set<String>> spaces = new TreeMap<>();
        confirmed.forEach(attempt ->
                spaces.computeIfAbsent("user " + attempt.userId(), id -> new TreeSet<>()).add(attempt.spaceId()));
        for (AuditReservation reservation : stored) {
            spaces.computeIfAbsent("user " + reservation.userId(), id -> new TreeSet<>()).add(reservation.spaceId());
            spaces.computeIfAbsent("vehicle " + reservation.vehicleRef(), id -> new TreeSet<>())
                    .add(reservation.spaceId());
        }
        List<String> offenders = new ArrayList<>(spaces.entrySet().stream()
                .filter(entry -> entry.getValue().size() > 1)
                .map(entry -> entry.getKey() + ": spaces " + String.join(", ", entry.getValue()))
                .toList());
        duplicates(stored, reservation -> reservation.userId() + " in space " + reservation.spaceId())
                .forEach(text -> offenders.add("two reservations of user " + text));
        return judgeUnique(UNIQUE_USER, confirmed.size() + " confirmed, " + stored.size() + " stored", offenders,
                "Check that the vehicle is locked, or has a unique constraint for vehicle and day");
    }

    private Check judgeUnique(Rule rule, String actual, List<String> offenders, String hint) {
        return offenders.isEmpty() && !evidence.hasFacts()
                ? rule.result(Status.INCOMPLETE, evidence.missingFacts())
                : rule.judge(actual, offenders, hint);
    }

    /** For offenders that consist of a reservation not being in the audit. */
    private Check judgeAbsence(Rule rule, String actual, List<String> offenders, String hint) {
        return evidence.isComplete(AuditSection.RESERVATIONS)
                ? rule.judge(actual, offenders, hint)
                : rule.judge(actual, List.of(), offenders, hint);
    }

    private Check confirmedStored(Rule rule) {
        Set<String> keys = stored.stream().map(item -> key(item.userId(), item.spaceId())).collect(Collectors.toSet());
        List<String> offenders = confirmed.stream()
                .filter(attempt -> !keys.contains(key(attempt.userId(), attempt.spaceId())))
                .map(Attempt::describe)
                .toList();
        return judgeAbsence(rule,
                confirmed.size() + " confirmed, " + (confirmed.size() - offenders.size()) + " of them stored",
                offenders, "A success was answered before the reservation was safely stored");
    }

    private Check explained(Rule rule) {
        Map<String, List<Attempt>> requests = evidence.of(ParkingBenchmark.RESERVE)
                .collect(Collectors.groupingBy(attempt -> key(attempt.userId(), attempt.spaceId())));
        List<String> offenders = new ArrayList<>();
        long unconfirmed = 0;
        for (AuditReservation reservation : stored) {
            List<Attempt> fitting =
                    requests.getOrDefault(key(reservation.userId(), reservation.spaceId()), List.of());
            if (fitting.stream().anyMatch(Attempt::succeeded)) {
                continue;
            }
            if (fitting.stream().anyMatch(Attempt::uncertain)) {
                unconfirmed++;
                continue;
            }
            offenders.add("reservation " + reservation.reservationId() + " of user " + reservation.userId() + ", space "
                    + reservation.spaceId() + (fitting.isEmpty() ? ": never requested" : ": the user was refused"));
        }
        String actual = stored.size() + " stored, " + unconfirmed + " of them without a confirmed answer";
        String hint = "A refused or unknown request must not leave a reservation";
        return evidence.knowsAllRequests()
                ? rule.judge(actual, offenders, hint)
                : rule.judge(actual, List.of(), offenders, hint);
    }

    private Check details(Rule rule) {
        Map<String, String> vehicles = evidence.audit().accounts().stream()
                .collect(Collectors.toMap(AuditAccount::userId, AuditAccount::vehicleRef, (first, second) -> first));
        List<String> wrong = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        for (AuditReservation item : stored) {
            String text = "reservation " + item.reservationId() + " of user " + item.userId() + ": " + item.date()
                    + ", vehicle " + item.vehicleRef();
            String vehicle = vehicles.get(item.userId());
            if (!item.date().equals(evidence.batch().booking().date())
                    || (vehicle != null && !vehicle.equals(item.vehicleRef()))) {
                wrong.add(text);
            } else if (vehicle == null) {
                unknown.add(text + ", but the audit has no account of this user");
            }
        }
        return rule.judge(stored.size() + " reservations compared", wrong, unknown,
                "Compare the date and vehicle of the reservation with the request");
    }

    private Check trueRejections(Rule rule) {
        Set<String> reservedSpaces = stored.stream().map(AuditReservation::spaceId).collect(Collectors.toSet());
        Set<String> usersWithSpace = stored.stream().map(AuditReservation::userId).collect(Collectors.toSet());
        List<Attempt> refused =
                evidence.of(ParkingBenchmark.RESERVE).filter(item -> item.outcome() == Outcome.REJECTED).toList();
        List<String> offenders = refused.stream()
                .filter(item -> (item.reason() == RejectionReason.SPACE_TAKEN
                                && !reservedSpaces.contains(item.spaceId()))
                        || (item.reason() == RejectionReason.ALREADY_HAS_SPACE
                                && !usersWithSpace.contains(item.userId())))
                .map(Attempt::describe)
                .toList();
        return judgeAbsence(rule, refused.size() + " refusals compared", offenders,
                "The application refused a request although the space or the user was free");
    }

    private Check expectedRejections() {
        List<String> offenders = evidence.attempts().stream()
                .filter(item -> item.outcome() == Outcome.REJECTED && !item.reason().expected())
                .map(Attempt::describe)
                .toList();
        return EXPECTED_REJECTIONS.judge(offenders.size() + " such refusals", offenders,
                "Users are funded and booking is open. Check the seed and the response rules");
    }

    private Check raceTotal(Rule rule) {
        long refused = evidence.of(ParkingBenchmark.RESERVE).filter(item ->
                item.outcome() == Outcome.REJECTED && item.reason().expected()).count();
        int winners = winners(evidence.workload());
        boolean rightAnswers = confirmed.size() == winners && refused == evidence.workload().users() - winners;
        boolean right = rightAnswers && stored.size() == winners;
        String actual = confirmed.size() + " successes, " + refused + " business refusals, " + stored.size() + " stored";
        if (evidence.of(ParkingBenchmark.RESERVE).filter(item -> item.record() != null).count()
                < evidence.workload().users()) {
            return rule.result(Status.INCOMPLETE, actual + ". Not every user has sent a request");
        }
        long open = evidence.of(ParkingBenchmark.RESERVE).filter(item -> item.outcome() == Outcome.PENDING).count();
        if (open > 0 && couldStillBeRight(winners, refused, open)) {
            return rule.result(Status.INCOMPLETE, actual + ". " + open + " accepted requests have no final outcome");
        }
        List<String> others = evidence.of(ParkingBenchmark.RESERVE)
                .filter(item -> !item.servedCorrectly()).map(Attempt::describe).toList();
        if (rightAnswers && stored.size() < winners && !evidence.isComplete(AuditSection.RESERVATIONS)) {
            return rule.result(Status.INCOMPLETE, actual + ". Reservations are missing in the audit");
        }
        return rule.result(right ? Status.PASS : Status.FAIL, actual, others,
                right ? null : "Every user must get a space or a business refusal, not an error");
    }

    /** Whether the race would be correct if the open requests ended in the right way. */
    private boolean couldStillBeRight(int winners, long refused, long open) {
        long losers = evidence.workload().users() - winners;
        boolean storedFits = stored.size() == winners
                || (stored.size() < winners && !evidence.isComplete(AuditSection.RESERVATIONS));
        return storedFits && confirmed.size() <= winners && refused <= losers
                && confirmed.size() + refused + open == evidence.workload().users();
    }

    private Check board(Rule rule) {
        if (evidence.board() == null) {
            return rule.result(Status.INCOMPLETE, evidence.boardProblem());
        }
        Set<String> reserved = stored.stream().map(AuditReservation::spaceId).collect(Collectors.toSet());
        List<String> offenders = new ArrayList<>();
        List<String> onlyOnBoard = new ArrayList<>();
        evidence.batch().spaces().stream().map(space -> space.key()).sorted().forEach(space -> {
            boolean onBoard = evidence.board().reserved().contains(space);
            if (!evidence.board().all().contains(space)) {
                offenders.add("space " + space + " is not on the board");
            } else if (onBoard && !reserved.contains(space)) {
                onlyOnBoard.add("space " + space + ": reserved only on the board");
            } else if (!onBoard && reserved.contains(space)) {
                offenders.add("space " + space + ": free on the board");
            }
        });
        boolean complete = evidence.isComplete(AuditSection.RESERVATIONS);
        if (complete) {
            offenders.addAll(onlyOnBoard);
        }
        return rule.judge(evidence.board().reserved().size() + " reserved on the board, " + reserved.size()
                + " in the audit", offenders, complete ? List.of() : onlyOnBoard, "The board may come from a cache that is not updated");
    }

    private Check isolated(Rule rule) {
        long others = evidence.audit().status().otherReservationsOnTargetDate();
        return rule.result(others == 0 ? Status.PASS : Status.INVALID, others + " other reservations", List.of(),
                others == 0 ? null : "Use an environment that nobody else uses during the test");
    }

    private static <T> Set<String> duplicates(List<T> items, Function<T, String> text) {
        Set<String> seen = new HashSet<>();
        Set<String> repeated = new TreeSet<>();
        for (T item : items) {
            if (!seen.add(text.apply(item))) {
                repeated.add(text.apply(item));
            }
        }
        return repeated;
    }

    private static String key(String userId, String spaceId) {
        return userId + '\n' + spaceId;
    }
}
