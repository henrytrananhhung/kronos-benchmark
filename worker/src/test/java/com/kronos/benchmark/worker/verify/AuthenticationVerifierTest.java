package com.kronos.benchmark.worker.verify;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.model.evidence.AuditAccount;
import com.kronos.benchmark.core.model.evidence.AuditCharge;
import com.kronos.benchmark.core.model.evidence.AuditOperation;
import com.kronos.benchmark.core.model.evidence.AuditReservation;
import com.kronos.benchmark.core.model.evidence.AuditStatus;
import com.kronos.benchmark.core.model.evidence.AuditTotals;
import com.kronos.benchmark.core.model.evidence.BalanceEvidence;
import com.kronos.benchmark.core.model.evidence.ChargeEvidence;
import com.kronos.benchmark.core.model.evidence.FinalOutcome;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.worker.model.AuditFacts;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CheckStatus;
import com.kronos.benchmark.worker.result.CleanupResult;
import com.kronos.benchmark.worker.result.Conformance;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AuthenticationVerifierTest {

    private static final LocalDate DATE = LocalDate.of(2026, 12, 17);
    /** Users u1 and u2 had no valid login. u3 reserved and u6 deposited with one. */
    private static final List<AuthenticationProbe> REFUSED = List.of(
            new AuthenticationProbe(ParkingBenchmark.RESERVE, ProbeLogin.MISSING, "u1", 401, Outcome.TECHNICAL_ERROR),
            new AuthenticationProbe(ParkingBenchmark.RESERVE, ProbeLogin.INVALID, "u2", 401, Outcome.TECHNICAL_ERROR),
            new AuthenticationProbe(ParkingBenchmark.RESERVE, ProbeLogin.VALID, "u3", 201, Outcome.SUCCESS),
            new AuthenticationProbe(ParkingBenchmark.DEPOSIT, ProbeLogin.VALID, "u6", 200, Outcome.SUCCESS));

    private final List<AuditReservation> reservations = new ArrayList<>(
            List.of(new AuditReservation("r3", "u3", "v3", "s3", DATE, null)));
    private final List<AuditCharge> charges = new ArrayList<>(List.of(new AuditCharge("c3", "u3", "r3", 1_000)));
    private final List<AuditAccount> accounts = new ArrayList<>(List.of(
            account("u1", 0, 0, 0), account("u2", 0, 0, 0), account("u3", 0, 0, 1_000), account("u6", 1, 1_000, 0)));
    private final List<AuditOperation> operations = new ArrayList<>();
    private boolean settled = true;
    private long outstanding;
    private long lostReservations;
    private BalanceEvidence balances = BalanceEvidence.AVAILABLE;

    private static AuditAccount account(String user, long deposits, long deposited, long charged) {
        return new AuditAccount(user, "v-" + user, 10_000L, deposits, deposited, charged, 10_000 + deposited - charged);
    }

    private static Check refusal(int missing, Outcome first, int invalid, Outcome second, int valid, Outcome third) {
        return AuthenticationVerifier.refusal(ParkingBenchmark.RESERVE, List.of(
                new AuthenticationProbe(ParkingBenchmark.RESERVE, ProbeLogin.MISSING, "u1", missing, first),
                new AuthenticationProbe(ParkingBenchmark.RESERVE, ProbeLogin.INVALID, "u2", invalid, second),
                new AuthenticationProbe(ParkingBenchmark.RESERVE, ProbeLogin.VALID, "u3", valid, third)), null);
    }

    private Check trace() {
        AuditStatus status = new AuditStatus("b", settled, outstanding, Instant.EPOCH, Instant.EPOCH, "test", DATE, 1_000L,
                "USD", new AuditTotals(
                        reservations.size() + lostReservations, charges.size(), accounts.size(), operations.size()),
                0, new AuditStatus.Evidence(ChargeEvidence.TRANSACTIONS, balances));
        return AuthenticationVerifier.noTrace(REFUSED, new AuditFacts(status, Duration.ZERO, Duration.ZERO,
                Duration.ZERO, reservations, charges, accounts, operations), null);
    }

    @ParameterizedTest(name = "{0} {1}, {2} {3}, then {4} {5}: {6}")
    @CsvSource({
        "401, TECHNICAL_ERROR, 401, TECHNICAL_ERROR, 201, SUCCESS, PASS",
        "403, TECHNICAL_ERROR, 401, TECHNICAL_ERROR, 202, PENDING, PASS",
        // A rule of the participant that describes 401 as a refusal changes nothing.
        "401, REJECTED, 401, REJECTED, 201, SUCCESS, PASS",
        "201, SUCCESS, 401, TECHNICAL_ERROR, 201, SUCCESS, FAIL",
        "401, TECHNICAL_ERROR, 201, SUCCESS, 201, SUCCESS, FAIL",
        "202, PENDING, 401, TECHNICAL_ERROR, 202, PENDING, FAIL",
        "500, TECHNICAL_ERROR, 201, SUCCESS, 201, SUCCESS, FAIL",
        "302, TECHNICAL_ERROR, 401, TECHNICAL_ERROR, 201, SUCCESS, INCOMPLETE",
        "401, TECHNICAL_ERROR, 400, TECHNICAL_ERROR, 201, SUCCESS, INCOMPLETE",
        "200, TECHNICAL_ERROR, 401, TECHNICAL_ERROR, 201, SUCCESS, INCOMPLETE",
        "409, REJECTED, 409, REJECTED, 201, SUCCESS, INCOMPLETE",
        "503, CAPACITY_ERROR, 401, TECHNICAL_ERROR, 201, SUCCESS, INCOMPLETE",
        "401, TECHNICAL_ERROR, 401, TECHNICAL_ERROR, 401, TECHNICAL_ERROR, INCOMPLETE",
        "401, TECHNICAL_ERROR, 401, TECHNICAL_ERROR, 409, REJECTED, INCOMPLETE"})
    @DisplayName("only 401 and 403 pass, a success fails, and everything else proves nothing")
    void answers(int missing, Outcome first, int invalid, Outcome second, int valid, Outcome third, CheckStatus expected) {
        assertThat(refusal(missing, first, invalid, second, valid, third).status()).isEqualTo(expected);
    }

    @Test
    @DisplayName("a request without an answer leaves the check open, but an accepted one before it stays a violation")
    void notCompletelyTested() {
        AuthenticationProbe refused = new AuthenticationProbe(
                ParkingBenchmark.RESERVE, ProbeLogin.MISSING, "u1", 401, Outcome.TECHNICAL_ERROR);
        AuthenticationProbe accepted = new AuthenticationProbe(
                ParkingBenchmark.RESERVE, ProbeLogin.MISSING, "u1", 201, Outcome.SUCCESS);

        assertThat(AuthenticationVerifier.refusal(ParkingBenchmark.RESERVE, List.of(refused), "No answer"))
                .satisfies(check -> assertThat(check.status()).isEqualTo(CheckStatus.INCOMPLETE))
                .satisfies(check -> assertThat(check.actual()).contains("No answer"));
        assertThat(AuthenticationVerifier.refusal(ParkingBenchmark.RESERVE, List.of(accepted), "No answer").status())
                .isEqualTo(CheckStatus.FAIL);
    }

    @Test
    @DisplayName("what users with a valid login did is no trace of the others")
    void clean() {
        operations.add(new AuditOperation("q1", "RESERVE", "u3", "s3", null, FinalOutcome.SUCCESS, null, "r3", Instant.EPOCH));

        assertThat(trace().status()).isEqualTo(CheckStatus.PASS);
    }

    @Test
    @DisplayName("every change by a user without a valid login is found, whatever the answer was")
    void traces() {
        reservations.add(new AuditReservation("r1", "u1", "v1", "s1", DATE, null));
        charges.add(new AuditCharge("c1", "u1", "r1", 1_000));
        accounts.set(0, account("u1", 0, 0, 1_000));
        accounts.set(1, account("u2", 1, 500, 0));
        operations.add(new AuditOperation("q2", "DEPOSIT", "u2", null, 500L, FinalOutcome.SUCCESS, null, null, Instant.EPOCH));

        assertThat(trace().status()).isEqualTo(CheckStatus.FAIL);
        assertThat(trace().offenders()).containsExactly("reservation r1 of user u1", "charge c1 of user u1",
                "user u1 was charged 1000", "user u2 has a deposit of 500", "background work q2 of user u2");
    }

    @Test
    @DisplayName("a deposit of the user who may only reserve is a trace too")
    void otherOperation() {
        accounts.set(2, account("u3", 1, 500, 1_000));

        assertThat(trace().offenders()).containsExactly("user u3 has a deposit of 500");
    }

    @Test
    @DisplayName("missing evidence is never a proof that nothing happened, and never hides a trace")
    void gaps() {
        outstanding = 1;
        assertThat(trace().status()).isEqualTo(CheckStatus.INCOMPLETE);
        outstanding = 0;
        lostReservations = 1;
        assertThat(trace().status()).isEqualTo(CheckStatus.INCOMPLETE);
        accounts.set(0, account("u1", 1, 500, 0));
        assertThat(trace().status()).isEqualTo(CheckStatus.FAIL);
        accounts.set(0, account("u1", 0, 0, 0));
        lostReservations = 0;
        balances = BalanceEvidence.UNAVAILABLE;
        assertThat(trace().status()).isEqualTo(CheckStatus.INCOMPLETE);
        settled = false;
        assertThat(trace().status()).isEqualTo(CheckStatus.INCOMPLETE);
        assertThat(AuthenticationVerifier.noTrace(REFUSED, null, "No answer").status()).isEqualTo(CheckStatus.INCOMPLETE);
    }

    @Test
    @DisplayName("the worst check decides, and an open API counts neither as passed nor as failed")
    void summary() {
        Check open = AuthenticationVerifier.notApplicable(ParkingBenchmark.READ_SPACES, "open");
        Check passed = refusal(401, Outcome.TECHNICAL_ERROR, 401, Outcome.TECHNICAL_ERROR, 201, Outcome.SUCCESS);
        Check failed = refusal(201, Outcome.SUCCESS, 401, Outcome.TECHNICAL_ERROR, 201, Outcome.SUCCESS);
        Check unclear = AuthenticationVerifier.refusal(ParkingBenchmark.DEPOSIT, List.of(), "No answer");

        assertThat(status(open)).isEqualTo(CheckStatus.NOT_APPLICABLE);
        assertThat(status(open, passed)).isEqualTo(CheckStatus.PASS);
        assertThat(status(open, passed, unclear)).isEqualTo(CheckStatus.INCOMPLETE);
        assertThat(status(unclear, failed, passed)).isEqualTo(CheckStatus.FAIL);
    }

    private static CheckStatus status(Check... checks) {
        return Conformance.of(List.of(checks), new CleanupResult(true, "clean")).status();
    }
}
