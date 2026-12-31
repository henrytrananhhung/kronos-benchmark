package com.kronos.benchmark.worker.verify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.kronos.benchmark.core.model.evidence.AuditAccount;
import com.kronos.benchmark.core.model.evidence.AuditCharge;
import com.kronos.benchmark.core.model.evidence.AuditReservation;
import com.kronos.benchmark.core.model.evidence.BalanceEvidence;
import com.kronos.benchmark.core.model.evidence.ChargeEvidence;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CheckStatus;
import com.kronos.benchmark.worker.result.Matching;
import com.kronos.benchmark.worker.result.MatchingSummary;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class VerifierTest {

    @Test
    @DisplayName("a correct run passes every rule")
    void correctRun() {
        VerificationFindings findings = Verifier.verify(new Scenario().build(), 0);

        assertThat(findings.checks()).extracting(Check::status)
                .containsOnly(CheckStatus.PASS, CheckStatus.NOT_APPLICABLE, CheckStatus.NOT_VERIFIED);
        assertThat(Verifier.verdict(findings.checks())).isEqualTo(Verdict.PASS);
        assertThat(findings.matching().reservations()).isEqualTo(new Matching(2, 0, 0, 0));
        assertThat(findings.matching().deposits()).isEqualTo(new Matching(0, 1, 0, 0));
    }

    /** Each row damages the correct run in one place and names the rule that must notice it. */
    static Stream<Arguments> damages() {
        return Stream.of(
                damage("two users get one space", "reservation.unique-space", CheckStatus.FAIL, run -> {
                    run.reserve(1, "u3", "s1", Outcome.SUCCESS, null, "r3");
                    run.store("r3", "u3", "s1");
                    run.account("u3", 1, 2_000, 1_000);
                }),
                damage("a double booking without any audit", "reservation.unique-space", CheckStatus.FAIL, run -> {
                    run.reserve(1, "u3", "s1", Outcome.SUCCESS, null, "r3");
                    run.auditReadable = false;
                }),
                damage("one user gets two spaces", "reservation.unique-user", CheckStatus.FAIL, run -> {
                    run.reserve(2, "u1", "s3", Outcome.SUCCESS, null, "r3");
                    run.store("r3", "u1", "s3");
                }),
                damage("the same reservation is stored twice", "reservation.unique-user", CheckStatus.FAIL,
                        run -> run.store("r9", "u1", "s1")),
                damage("a confirmed reservation is lost", "reservation.confirmed-stored", CheckStatus.FAIL,
                        run -> run.reservations.removeFirst()),
                damage("a refused request was stored", "reservation.explained", CheckStatus.FAIL,
                        run -> run.reserve(0, "u1", "s1", Outcome.REJECTED, RejectionReason.SPACE_TAKEN, null)),
                damage("a reservation that nobody requested", "reservation.explained", CheckStatus.FAIL,
                        run -> run.store("r9", "u3", "s3")),
                damage("the same, but k6 crashed", "reservation.explained", CheckStatus.INCOMPLETE, run -> {
                    run.store("r9", "u3", "s3");
                    run.account("u3", 1, 2_000, 1_000);
                    run.boardReserved = Set.of("s1", "s2", "s3");
                    run.k6Finished = false;
                }),
                damage("the same, but our last record is lost", "reservation.explained", CheckStatus.INCOMPLETE, run -> {
                    loseLastRecord(run);
                    run.store("r9", "u3", "s3");
                    run.account("u3", 1, 2_000, 1_000);
                    run.boardReserved = Set.of("s1", "s2", "s3");
                }),
                damage("our last record is lost, and two users got one space", "reservation.unique-space",
                        CheckStatus.FAIL, run -> {
                            loseLastRecord(run);
                            run.store("r9", "u3", "s1");
                            run.account("u3", 1, 2_000, 1_000);
                        }),
                damage("our last record is lost, and an unknown deposit is stored", "financial.deposits",
                        CheckStatus.INCOMPLETE, run -> {
                            loseLastRecord(run);
                            run.account("u3", 2, 4_000, 0);
                        }),
                damage("our last record is lost, and a confirmed deposit too", "financial.deposits", CheckStatus.FAIL,
                        run -> {
                            loseLastRecord(run);
                            run.account("u3", 0, 0, 0);
                        }),
                damage("a reservation for another vehicle", "reservation.details", CheckStatus.FAIL,
                        run -> run.reservations.set(0,
                                new AuditReservation("r1", "u1", "other", "s1", Scenario.DATE, null))),
                damage("a reservation for another day", "reservation.details", CheckStatus.FAIL,
                        run -> run.reservations.set(0,
                                new AuditReservation("r1", "u1", "v-u1", "s1", Scenario.DATE.plusDays(1), null))),
                damage("\"space taken\" for a free space", "reservation.true-rejections", CheckStatus.FAIL,
                        run -> run.reserve(1, "u2", "s3", Outcome.REJECTED, RejectionReason.SPACE_TAKEN, null)),
                damage("\"already has a space\" for a user without one", "reservation.true-rejections", CheckStatus.FAIL,
                        run -> run.reserve(1, "u3", "s1", Outcome.REJECTED, RejectionReason.ALREADY_HAS_SPACE, null)),
                damage("a funded user is told to have no money", "reservation.expected-rejections", CheckStatus.FAIL,
                        run -> run.reserve(1, "u3", "s1", Outcome.REJECTED, RejectionReason.INSUFFICIENT_BALANCE,
                                null)),
                damage("a refusal without a reason that Kronos knows", "reservation.expected-rejections", CheckStatus.FAIL,
                        run -> run.reserve(1, "u3", "s1", Outcome.REJECTED, RejectionReason.OTHER, null)),
                damage("the board is out of date", "reservation.board", CheckStatus.FAIL,
                        run -> run.boardReserved = Set.of("s1")),
                damage("somebody else uses the spaces", "reservation.isolated", CheckStatus.INVALID,
                        run -> run.otherReservations = 1),
                damage("the price changed", "financial.price", CheckStatus.FAIL, run -> run.auditPrice = 900),
                damage("a reservation is charged twice", "financial.one-charge", CheckStatus.FAIL,
                        run -> run.charges.add(new AuditCharge("c9", "u1", "r1", 1_000))),
                damage("a reservation is not charged", "financial.one-charge", CheckStatus.FAIL,
                        run -> run.charges.removeFirst()),
                damage("a charge without a reservation", "financial.one-charge", CheckStatus.FAIL,
                        run -> run.charges.add(new AuditCharge("c9", "u3", null, 1_000))),
                damage("the wrong user is charged", "financial.one-charge", CheckStatus.FAIL,
                        run -> run.charges.set(0, new AuditCharge("c-r1", "u3", "r1", 1_000))),
                damage("the wrong amount is charged", "financial.one-charge", CheckStatus.FAIL,
                        run -> run.charges.set(0, new AuditCharge("c-r1", "u1", "r1", 999))),
                damage("the application stores no charges", "financial.one-charge", CheckStatus.INCOMPLETE,
                        run -> run.chargeEvidence = ChargeEvidence.UNAVAILABLE),
                damage("the account is charged twice", "financial.charged-total", CheckStatus.FAIL,
                        run -> run.account("u1", 0, 0, 2_000)),
                damage("a balance does not add up", "financial.balance", CheckStatus.FAIL, run -> {
                    var old = run.accounts.removeFirst();
                    run.accounts.add(new com.kronos.benchmark.core.model.evidence.AuditAccount(old.userId(),
                            old.vehicleRef(), old.openingMinor(), 0L, 0L, 1_000L, 10_000L));
                }),
                damage("another opening balance", "financial.opening", CheckStatus.FAIL, run -> {
                    run.accounts.removeFirst();
                    run.accounts.add(new com.kronos.benchmark.core.model.evidence.AuditAccount(
                            "u1", "v-u1", 5_000L, 0L, 0L, 1_000L, 4_000L));
                }),
                damage("a confirmed deposit is lost", "financial.deposits", CheckStatus.FAIL,
                        run -> run.account("u3", 0, 0, 0)),
                damage("a deposit is counted twice", "financial.deposits", CheckStatus.FAIL,
                        run -> run.account("u3", 2, 4_000, 0)),
                damage("a deposit has another amount", "financial.deposits", CheckStatus.FAIL,
                        run -> run.account("u3", 1, 1_999, 0)),
                damage("the application reports no balances", "financial.deposits", CheckStatus.INCOMPLETE,
                        run -> run.balanceEvidence = BalanceEvidence.UNAVAILABLE),
                damage("a record is missing", "reconciliation.records", CheckStatus.INCOMPLETE, run -> run.loseRecord(1)),
                damage("k6 crashed", "reconciliation.records", CheckStatus.INCOMPLETE, run -> run.k6Finished = false),
                damage("the application does not finish", "reconciliation.settled", CheckStatus.INCOMPLETE,
                        run -> run.settled = false),
                damage("the audit does not answer", "reconciliation.settled", CheckStatus.INCOMPLETE,
                        run -> run.auditReadable = false),
                damage("a page of the audit is missing", "reconciliation.audit-complete", CheckStatus.INCOMPLETE,
                        run -> run.extraTotal = 1),
                damage("a user is missing in the audit", "reconciliation.audit-complete", CheckStatus.INCOMPLETE,
                        run -> run.accounts.removeFirst()),
                damage("the vehicle cannot be compared", "reservation.details", CheckStatus.INCOMPLETE,
                        run -> run.accounts.removeFirst()),
                damage("a user is missing, and another has the wrong vehicle", "reservation.details", CheckStatus.FAIL,
                        run -> {
                            run.accounts.removeFirst();
                            run.reservations.set(1,
                                    new AuditReservation("r2", "u2", "other", "s2", Scenario.DATE, null));
                        }),
                damage("a user is missing, and the reservation is for another day", "reservation.details",
                        CheckStatus.FAIL, run -> {
                            run.accounts.removeFirst();
                            run.reservations.set(0, new AuditReservation("r1", "u1", "v-u1", "s1",
                                    Scenario.DATE.plusDays(1), null));
                        }),
                damage("a user is missing, and another lost a deposit", "financial.deposits", CheckStatus.FAIL, run -> {
                    run.accounts.removeFirst();
                    run.account("u3", 0, 0, 0);
                }),
                damage("amounts of one account are missing", "financial.balance", CheckStatus.INCOMPLETE,
                        run -> run.hideAmounts("u1")),
                damage("amounts of one account are missing, and another lost a deposit", "financial.deposits",
                        CheckStatus.FAIL, run -> {
                            run.account("u3", 0, 0, 0);
                            run.hideAmounts("u1");
                        }),
                damage("a reservation was not delivered with the audit", "reservation.confirmed-stored",
                        CheckStatus.INCOMPLETE, run -> {
                            run.reservations.removeFirst();
                            run.extraTotal = 1;
                        }),
                damage("the same, with a double charge of another user", "financial.one-charge", CheckStatus.FAIL, run -> {
                    run.reservations.removeFirst();
                    run.extraTotal = 1;
                    run.charges.add(new AuditCharge("c9", "u2", "r2", 1_000));
                }),
                damage("the same, with a space given to two users", "reservation.unique-space", CheckStatus.FAIL, run -> {
                    run.reserve(1, "u3", "s1", Outcome.SUCCESS, null, "r3");
                    run.extraTotal = 1;
                }),
                damage("an answer is an error", "performance.served", CheckStatus.REPORTED,
                        run -> run.reserve(1, "u2", "s1", Outcome.TECHNICAL_ERROR, null, null)),
                damage("every deposit is an error", "performance.served", CheckStatus.INCOMPLETE, run -> {
                    run.deposit(4, "u3", 2_000, Outcome.TECHNICAL_ERROR);
                    run.account("u3", 0, 0, 0);
                }),
                damage("a refusal beside an error for the same space", "reservation.true-rejections",
                        CheckStatus.INCOMPLETE, run -> {
                            run.reserve(1, "u2", "s3", Outcome.REJECTED, RejectionReason.SPACE_TAKEN, null);
                            run.reserve(2, "u1", "s3", Outcome.TECHNICAL_ERROR, null, null);
                        }),
                damage("a reservation is charged without enough money", "financial.balance", CheckStatus.FAIL, run -> {
                    run.accounts.removeIf(account -> account.userId().equals("u1"));
                    run.accounts.add(new com.kronos.benchmark.core.model.evidence.AuditAccount("u1", "v-u1", 10_000L,
                            0L, 0L, 11_000L, -1_000L));
                }),
                damage("k6 did not send enough", "performance.load-delivered", CheckStatus.REPORTED, run -> {
                    run.attempts.removeLast();
                    run.attempts.removeLast();
                    run.account("u3", 0, 0, 0);
                    run.dropped = 2;
                }),
                damage("operations are missing that k6 did not drop", "performance.load-delivered", CheckStatus.INVALID,
                        run -> {
                            run.attempts.removeLast();
                            run.attempts.removeLast();
                            run.account("u3", 0, 0, 0);
                        }));
    }

    private static void loseLastRecord(Scenario run) {
        run.attempts.removeLast();
        run.lostRecords = 1;
    }

    @ParameterizedTest(name = "{0}: {1} is {2}")
    @MethodSource("damages")
    void damageIsFound(String name, String rule, CheckStatus expected, Consumer<Scenario> damage) {
        Scenario scenario = new Scenario();
        damage.accept(scenario);

        List<Check> checks = Verifier.verify(scenario.build(), 0).checks();

        assertThat(checks).filteredOn(check -> check.id().equals(rule)).singleElement()
                .satisfies(check -> assertThat(check.status()).as(check.actual()).isEqualTo(expected));
        // A reported measurement never changes the verdict.
        Verdict verdict = expected == CheckStatus.REPORTED ? Verdict.PASS : Verdict.valueOf(expected.name());
        assertThat(Verifier.verdict(checks)).as(unusual(checks)).isEqualTo(verdict);
    }

    @Test
    @DisplayName("a balance below zero fails as before, and its text has words instead of a minus")
    void amountsBelowZero() {
        Scenario scenario = new Scenario();
        scenario.accounts.removeIf(account -> account.userId().equals("u1") || account.userId().equals("u2"));
        scenario.accounts.add(new AuditAccount("u1", "v-u1", 10_000L, 0L, 0L, 11_000L, -1_000L));
        scenario.accounts.add(new AuditAccount("u2", "v-u2", -5L, 0L, 0L, 1_000L, 7L));

        List<Check> checks = Verifier.verify(scenario.build(), 0).checks();

        assertThat(checks).filteredOn(check -> check.id().equals("financial.balance")).singleElement()
                .satisfies(check -> {
                    assertThat(check.status()).isEqualTo(CheckStatus.FAIL);
                    assertThat(check.offenders()).containsExactly(
                            "user u1: closing 1000 below zero", "user u2: closing 7 instead of 1005 below zero");
                });
        assertThat(checks).filteredOn(check -> check.id().equals("financial.opening")).singleElement()
                .satisfies(check -> assertThat(check.offenders())
                        .containsExactly("user u2: opening 5 below zero, seeded 10000"));
    }

    /** Names the rules behind an unexpected verdict. */
    private static String unusual(List<Check> checks) {
        return checks.stream()
                .filter(check -> check.status() == CheckStatus.FAIL || check.status() == CheckStatus.INCOMPLETE
                        || check.status() == CheckStatus.INVALID)
                .map(check -> check.id() + " " + check.status() + " " + check.offenders())
                .collect(Collectors.joining("\n"));
    }

    @Test
    @DisplayName("business correctness has its own verdict; a known shortfall keeps it, missing evidence needs a review")
    void correctnessApart() {
        Scenario errors = new Scenario();
        errors.reserve(1, "u2", "s1", Outcome.TECHNICAL_ERROR, null, null);
        assertThat(Verifier.correctness(Verifier.verify(errors.build(), 0).checks())).isEqualTo(Verdict.PASS);

        Scenario undelivered = new Scenario();
        undelivered.attempts.removeLast();
        undelivered.attempts.removeLast();
        undelivered.account("u3", 0, 0, 0);
        undelivered.dropped = 2;
        List<Check> checks = Verifier.verify(undelivered.build(), 0).checks();
        assertThat(Verifier.verdict(checks)).isEqualTo(Verdict.PASS);
        assertThat(Verifier.correctness(checks)).isEqualTo(Verdict.PASS);

        // Without the drops, nothing explains the gap: the evidence needs a review, correctness still passes.
        undelivered.dropped = 0;
        checks = Verifier.verify(undelivered.build(), 0).checks();
        assertThat(Verifier.verdict(checks)).isEqualTo(Verdict.INVALID);
        assertThat(Verifier.correctness(checks)).isEqualTo(Verdict.PASS);

        Scenario doubleCharge = new Scenario();
        doubleCharge.charges.add(new com.kronos.benchmark.core.model.evidence.AuditCharge("c-x", "u1", "r1", 1_000));
        assertThat(Verifier.correctness(Verifier.verify(doubleCharge.build(), 0).checks())).isEqualTo(Verdict.FAIL);
    }

    @Test
    @DisplayName("a timeout whose reservation and deposit exist once is no violation")
    void committedWithoutConfirmation() {
        Scenario scenario = new Scenario();
        scenario.reserve(0, "u1", "s1", Outcome.UNKNOWN, null, null);
        scenario.deposit(4, "u3", 2_000, Outcome.UNKNOWN);

        assertOnlyNotServed(scenario);
    }

    @Test
    @DisplayName("a timeout that stored nothing is no violation either")
    void unconfirmedAndNotCommitted() {
        Scenario scenario = new Scenario();
        scenario.deposit(4, "u3", 2_000, Outcome.UNKNOWN);
        scenario.account("u3", 0, 0, 0);

        assertOnlyNotServed(scenario);
    }

    /**
     * No rule fails. Only the requests are open: the only deposit of the run got no answer, so not one deposit shows that
     * the application handles them.
     */
    private static void assertOnlyNotServed(Scenario scenario) {
        List<Check> checks = Verifier.verify(scenario.build(), 0).checks();
        assertThat(checks).filteredOn(check -> check.status() != CheckStatus.PASS
                        && check.status() != CheckStatus.NOT_APPLICABLE && check.status() != CheckStatus.NOT_VERIFIED)
                .extracting(Check::id, Check::status).containsExactly(tuple("performance.served", CheckStatus.INCOMPLETE));
    }

    @Test
    @DisplayName("bad answers are not judged when we did not deliver the load")
    void noPerformanceFailWithoutLoad() {
        Scenario scenario = new Scenario();
        scenario.reserve(1, "u2", "s1", Outcome.CAPACITY_ERROR, null, null);
        scenario.attempts.removeLast();
        scenario.attempts.removeLast();
        scenario.account("u3", 0, 0, 0);

        assertThat(Verifier.verdict(Verifier.verify(scenario.build(), 0).checks())).isEqualTo(Verdict.INVALID);
    }

    @Test
    @DisplayName("without IDs, repeated requests are ambiguous and single ones are inferred")
    void matchLevels() {
        Scenario scenario = new Scenario();
        scenario.reserve(0, "u1", "s1", Outcome.SUCCESS, null, null);
        scenario.reserve(3, "u2", "s2", Outcome.SUCCESS, null, null);
        scenario.reserve(1, "u2", "s2", Outcome.UNKNOWN, null, null);
        scenario.deposit(6, "u3", 2_000, Outcome.SUCCESS);
        scenario.account("u3", 2, 4_000, 0);

        MatchingSummary matching = Verifier.verify(scenario.build(), 0).matching();

        assertThat(matching.reservations()).isEqualTo(new Matching(0, 1, 1, 0));
        assertThat(matching.deposits()).isEqualTo(new Matching(0, 0, 2, 0));
    }

    private static Arguments damage(String name, String rule, CheckStatus status, Consumer<Scenario> damage) {
        return arguments(name, rule, status, damage);
    }
}
