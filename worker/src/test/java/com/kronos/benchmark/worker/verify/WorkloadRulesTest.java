package com.kronos.benchmark.worker.verify;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import com.kronos.benchmark.core.model.run.OperationMix;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.run.WorkloadType;
import com.kronos.benchmark.worker.load.OperationRecord;
import com.kronos.benchmark.worker.plan.PlannedOperation;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CheckStatus;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Rules that depend on the workload: the expectation of a race, and operations that a mix leaves out. */
class WorkloadRulesTest {

    private static final List<String> RESERVATION_CHECKS = List.of("reservation.unique-space",
            "reservation.unique-user", "reservation.confirmed-stored", "reservation.explained", "reservation.details",
            "reservation.true-rejections", "reservation.first-come-first-served");

    private static VerificationFindings verify(Scenario scenario) {
        return Verifier.verify(scenario.build(), 0);
    }

    private static Optional<Check> find(Scenario scenario, String id) {
        return verify(scenario).checks().stream().filter(check -> check.id().equals(id)).findFirst();
    }

    private static Check check(Scenario scenario, String id) {
        return find(scenario, id).orElseThrow();
    }

    private static CheckStatus status(Scenario scenario, String id) {
        return check(scenario, id).status();
    }

    static OperationMix mix(int... shares) {
        return OperationMix.of(ParkingBenchmark.OPERATIONS, shares);
    }

    /** A constant load of the scenario's three users with only the given operations, all of them confirmed. */
    static Scenario only(OperationMix mix, int operations) {
        Scenario scenario = new Scenario();
        scenario.workload = new Workload("sustained-1", WorkloadType.SUSTAINED, 3, 3, 1, operations, 0, 1, 1, 1, mix);
        scenario.attempts.clear();
        scenario.reservations.clear();
        scenario.charges.clear();
        scenario.boardReserved = new HashSet<>();
        scenario.account("u1", 0, 0, 0);
        scenario.account("u2", 0, 0, 0);
        scenario.account("u3", 0, 0, 0);
        return scenario;
    }

    /** A race of the given users for 80 spaces, with the given winners and business refusals for everybody else. */
    static Scenario race(int users, int winners) {
        Scenario scenario = new Scenario();
        scenario.workload = Workload.race(users);
        scenario.attempts.clear();
        scenario.reservations.clear();
        scenario.charges.clear();
        scenario.accounts.clear();
        for (int user = 0; user < users; user++) {
            String userId = "u" + (user + 1);
            String space = "s" + (user % 80 + 1);
            if (user < winners) {
                scenario.reserve(user, userId, space, Outcome.SUCCESS, null, "r" + user);
                scenario.store("r" + user, userId, space);
                scenario.account(userId, 0, 0, 1_000);
            } else {
                scenario.reserve(user, userId, space, Outcome.REJECTED, RejectionReason.SPACE_TAKEN, null);
                scenario.account(userId, 0, 0, 0);
            }
        }
        return scenario;
    }

    @ParameterizedTest(name = "{0} users: {1} successes and {2} refusals")
    @CsvSource({"30, 30, 0", "80, 80, 0", "100, 80, 20", "200, 80, 120", "500, 80, 420", "1000, 80, 920"})
    @DisplayName("a race expects one winner per space while there are enough users, and refusals for the rest")
    void raceExpectation(int users, int successes, int refusals) {
        Check total = check(race(users, successes), "reservation.race-total");

        assertThat(total.status()).as(total.actual()).isEqualTo(CheckStatus.PASS);
        assertThat(total.expected()).isEqualTo(successes + " stored reservations, one for every space that a user asked for");
        assertThat(total.actual()).startsWith(successes + " stored, " + successes + " confirmed");
        Check served = check(race(users, successes), "performance.served");
        assertThat(served.status()).as(served.actual()).isEqualTo(CheckStatus.PASS);
        assertThat(served.actual()).endsWith("Expected: " + successes + " successes and " + refusals
                + " business refusals");
    }

    @Test
    @DisplayName("the official race keeps its rule, and a race with too few or too many winners fails")
    void raceFailures() {
        Check official = check(race(1_000, 80), "reservation.race-total");
        assertThat(official.description()).isEqualTo("The race has exactly one winner per space");
        assertThat(official.expected()).isEqualTo("80 stored reservations, one for every space that a user asked for");

        assertThat(status(race(200, 79), "reservation.race-total")).isEqualTo(CheckStatus.FAIL);
        assertThat(status(race(30, 29), "reservation.race-total")).isEqualTo(CheckStatus.FAIL);
        // A success that was never stored breaks another rule; the race itself judges what is stored.
        Scenario everybodyWins = race(100, 80);
        everybodyWins.reserve(80, "u81", "s1", Outcome.SUCCESS, null, "r80");
        assertThat(status(everybodyWins, "reservation.race-total")).isEqualTo(CheckStatus.PASS);
        assertThat(status(everybodyWins, "reservation.confirmed-stored")).isEqualTo(CheckStatus.FAIL);
        everybodyWins.store("r80", "u81", "s1");
        assertThat(status(everybodyWins, "reservation.race-total")).isEqualTo(CheckStatus.FAIL);
    }

    @Test
    @DisplayName("a race leaves out deposits: their check is not applicable, and no deposit may appear")
    void raceWithoutDeposits() {
        Scenario scenario = race(100, 80);

        assertThat(status(scenario, "financial.deposits")).isEqualTo(CheckStatus.NOT_APPLICABLE);
        assertThat(status(scenario, "reconciliation.excluded-untouched")).isEqualTo(CheckStatus.PASS);
        assertThat(verify(scenario).notes()).anyMatch(note -> note.startsWith("Not measured: 100 reads"));

        scenario.account("u90", 1, 2_000, 0);
        assertThat(status(scenario, "financial.deposits")).isEqualTo(CheckStatus.FAIL);
        assertThat(status(scenario, "reconciliation.excluded-untouched")).isEqualTo(CheckStatus.FAIL);
    }

    @Test
    @DisplayName("deposits only: reservation and charge checks are not applicable, never passed")
    void depositsOnly() {
        Scenario scenario = only(mix(0, 0, 100), 2);
        scenario.deposit(0, "u3", 2_000, Outcome.SUCCESS);
        scenario.deposit(1, "u1", 1_000, Outcome.SUCCESS);
        scenario.account("u1", 1, 1_000, 0);
        scenario.account("u3", 1, 2_000, 0);
        VerificationFindings findings = verify(scenario);

        for (String id : RESERVATION_CHECKS) {
            assertThat(status(scenario, id)).as(id).isEqualTo(CheckStatus.NOT_APPLICABLE);
        }
        assertThat(status(scenario, "financial.one-charge")).isEqualTo(CheckStatus.NOT_APPLICABLE);
        assertThat(status(scenario, "financial.charged-total")).isEqualTo(CheckStatus.NOT_APPLICABLE);
        assertThat(status(scenario, "financial.deposits")).isEqualTo(CheckStatus.PASS);
        assertThat(status(scenario, "financial.balance")).isEqualTo(CheckStatus.PASS);
        assertThat(status(scenario, "reconciliation.excluded-untouched")).isEqualTo(CheckStatus.PASS);
        assertThat(check(scenario, "reconciliation.excluded-untouched").actual()).contains("0 reservations, 0 charges");
        assertThat(findings.metrics().byOperation()).containsOnlyKeys("deposit");
        assertThat(Verifier.verdict(findings.checks())).isEqualTo(Verdict.PASS);
    }

    @Test
    @DisplayName("deposits only: a reservation or charge that nobody requested fails")
    void depositsOnlyWithReservation() {
        Scenario scenario = only(mix(0, 0, 100), 1);
        scenario.deposit(0, "u3", 2_000, Outcome.SUCCESS);
        scenario.account("u3", 1, 2_000, 0);
        scenario.store("r9", "u1", "s1");
        scenario.account("u1", 0, 0, 1_000);

        assertThat(status(scenario, "reservation.explained")).isEqualTo(CheckStatus.FAIL);
        assertThat(status(scenario, "reconciliation.excluded-untouched")).isEqualTo(CheckStatus.FAIL);
        assertThat(check(scenario, "reconciliation.excluded-untouched").offenders())
                .contains("reservation r9 of user u1, although no reservation was planned");
        assertThat(Verifier.verdict(verify(scenario).checks())).isEqualTo(Verdict.FAIL);

        Scenario charged = only(mix(0, 0, 100), 1);
        charged.deposit(0, "u3", 2_000, Outcome.SUCCESS);
        charged.account("u3", 1, 2_000, 0);
        charged.account("u2", 0, 0, 1_000);
        assertThat(status(charged, "financial.charged-total")).isEqualTo(CheckStatus.FAIL);
        assertThat(status(charged, "reconciliation.excluded-untouched")).isEqualTo(CheckStatus.FAIL);
    }

    @Test
    @DisplayName("reservations only: the deposit check is not applicable, and a deposit that nobody requested fails")
    void reservationsOnly() {
        Scenario scenario = only(ParkingBenchmark.RACE_MIX, 2);
        scenario.reserve(0, "u1", "s1", Outcome.SUCCESS, null, "r1");
        scenario.reserve(1, "u2", "s1", Outcome.REJECTED, RejectionReason.SPACE_TAKEN, null);
        scenario.store("r1", "u1", "s1");
        scenario.account("u1", 0, 0, 1_000);
        scenario.boardReserved = new HashSet<>(List.of("s1"));

        assertThat(status(scenario, "financial.deposits")).isEqualTo(CheckStatus.NOT_APPLICABLE);
        assertThat(status(scenario, "reservation.unique-space")).isEqualTo(CheckStatus.PASS);
        assertThat(status(scenario, "financial.one-charge")).isEqualTo(CheckStatus.PASS);
        assertThat(status(scenario, "reconciliation.excluded-untouched")).isEqualTo(CheckStatus.PASS);

        scenario.account("u3", 1, 2_000, 0);
        assertThat(status(scenario, "financial.deposits")).isEqualTo(CheckStatus.FAIL);
        assertThat(status(scenario, "reconciliation.excluded-untouched")).isEqualTo(CheckStatus.FAIL);
    }

    @Test
    @DisplayName("a double booking is still found when reservations were left out of the workload")
    void doubleBookingWithoutReservations() {
        Scenario scenario = only(mix(0, 100, 0), 1);
        scenario.attempts.add(read(0));
        scenario.store("r1", "u1", "s1");
        scenario.store("r2", "u2", "s1");
        scenario.account("u1", 0, 0, 1_000);
        scenario.account("u2", 0, 0, 1_000);
        scenario.boardReserved = new HashSet<>(List.of("s1"));

        assertThat(status(scenario, "reservation.unique-space")).isEqualTo(CheckStatus.FAIL);
        assertThat(status(scenario, "reconciliation.excluded-untouched")).isEqualTo(CheckStatus.FAIL);
    }

    @Test
    @DisplayName("spaces only: every check of reservations, charges and deposits is not applicable")
    void spacesOnly() {
        Scenario scenario = only(mix(0, 100, 0), 2);
        scenario.attempts.add(read(0));
        scenario.attempts.add(read(1));
        List<Check> checks = verify(scenario).checks();

        for (String id : RESERVATION_CHECKS) {
            assertThat(status(scenario, id)).as(id).isEqualTo(CheckStatus.NOT_APPLICABLE);
        }
        for (String id : List.of("financial.one-charge", "financial.charged-total", "financial.deposits")) {
            assertThat(status(scenario, id)).as(id).isEqualTo(CheckStatus.NOT_APPLICABLE);
        }
        assertThat(status(scenario, "reconciliation.excluded-untouched")).isEqualTo(CheckStatus.PASS);
        assertThat(status(scenario, "financial.balance")).isEqualTo(CheckStatus.PASS);
        assertThat(Verifier.verdict(checks)).isEqualTo(Verdict.PASS);
        assertThat(verify(scenario).notes()).noneMatch(note -> note.startsWith("Not measured"));
    }

    @Test
    @DisplayName("a planned operation that was not delivered is never treated as left out")
    void plannedButNotDelivered() {
        Scenario scenario = new Scenario();
        scenario.loseRecord(4);

        assertThat(scenario.workload.planned().of(ParkingBenchmark.DEPOSIT)).isEqualTo(1);
        assertThat(status(scenario, "financial.deposits")).isNotEqualTo(CheckStatus.NOT_APPLICABLE);
        assertThat(find(scenario, "reconciliation.excluded-untouched")).isEmpty();
        assertThat(Verifier.verdict(verify(scenario).checks())).isNotEqualTo(Verdict.PASS);
    }

    @Test
    @DisplayName("with the standard mix nothing is left out, and no check changes")
    void standardMix() {
        Scenario scenario = new Scenario();

        assertThat(find(scenario, "reconciliation.excluded-untouched")).isEmpty();
        assertThat(verify(scenario).checks()).noneMatch(check -> check.status() == CheckStatus.NOT_APPLICABLE
                && (check.id().startsWith("reservation.") || check.id().startsWith("financial.")));
        assertThat(Verifier.verdict(verify(scenario).checks())).isEqualTo(Verdict.PASS);
    }

    static Attempt read(int index) {
        long sent = Scenario.START + index * 1_000L;
        return new Attempt(new PlannedOperation(index, ParkingBenchmark.READ_SPACES, 0, -1, 0,
                new UUID(0, index)),
                new OperationRecord(index, sent, sent + 5, 200, Outcome.SUCCESS, null,
                        5, null, 0),
                "u1", null, null, Outcome.SUCCESS, null, sent + 5, true);
    }
}
