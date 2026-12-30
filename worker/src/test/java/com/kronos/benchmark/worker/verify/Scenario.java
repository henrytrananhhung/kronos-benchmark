package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.evidence.AuditAccount;
import com.kronos.benchmark.core.model.evidence.AuditCharge;
import com.kronos.benchmark.core.model.evidence.AuditOperation;
import com.kronos.benchmark.core.model.evidence.AuditReservation;
import com.kronos.benchmark.core.model.evidence.AuditStatus;
import com.kronos.benchmark.core.model.evidence.AuditTotals;
import com.kronos.benchmark.core.model.evidence.BalanceEvidence;
import com.kronos.benchmark.core.model.evidence.ChargeEvidence;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.run.WorkloadType;
import com.kronos.benchmark.core.model.seed.Booking;
import com.kronos.benchmark.core.model.seed.SeededSpace;
import com.kronos.benchmark.core.model.seed.SeededUser;
import com.kronos.benchmark.worker.load.GeneratorUsage;
import com.kronos.benchmark.worker.load.K6Summary;
import com.kronos.benchmark.worker.load.LoadResult;
import com.kronos.benchmark.worker.load.OperationRecord;
import com.kronos.benchmark.worker.model.AuditFacts;
import com.kronos.benchmark.worker.model.BoardState;
import com.kronos.benchmark.worker.model.Limits;
import com.kronos.benchmark.worker.model.SeededBatch;
import com.kronos.benchmark.worker.plan.PlannedOperation;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import tools.jackson.databind.node.JsonNodeFactory;

/**
 * A small, completely correct run that tests can damage in one place. Two users reserve a space, two requests are
 * refused, one user deposits money and one reads the board.
 */
final class Scenario {

    static final long START = 1_797_000_000_000L;
    static final LocalDate DATE = LocalDate.of(2026, 12, 17);
    private static final long PRICE = 1_000;
    private static final long OPENING = 10_000;

    Workload workload = new Workload("trial", WorkloadType.SUSTAINED, 3, 3, 1, 6, 0, 1, 1, 1, null);
    final List<Attempt> attempts = new ArrayList<>();
    final List<AuditReservation> reservations = new ArrayList<>();
    final List<AuditCharge> charges = new ArrayList<>();
    final List<AuditAccount> accounts = new ArrayList<>();
    final List<AuditOperation> operations = new ArrayList<>();
    Set<String> boardReserved = new HashSet<>(Set.of("s1", "s2"));
    ChargeEvidence chargeEvidence = ChargeEvidence.TRANSACTIONS;
    BalanceEvidence balanceEvidence = BalanceEvidence.AVAILABLE;
    boolean settled = true;
    long outstanding;
    Duration settlement = Duration.ZERO;
    boolean auditReadable = true;
    boolean k6Finished = true;
    long auditPrice = PRICE;
    long otherReservations;
    long extraTotal;
    long dropped;
    /** Requests that k6 finished after the last one we have a record of. */
    int lostRecords;

    Scenario() {
        reserve(0, "u1", "s1", Outcome.SUCCESS, null, "r1");
        reserve(1, "u2", "s1", Outcome.REJECTED, RejectionReason.SPACE_TAKEN, null);
        reserve(2, "u1", "s2", Outcome.REJECTED, RejectionReason.ALREADY_HAS_SPACE, null);
        reserve(3, "u2", "s2", Outcome.SUCCESS, null, "r2");
        deposit(4, "u3", 2_000, Outcome.SUCCESS);
        attempts.add(attempt(5, ParkingBenchmark.READ_SPACES, "u3", null, 0, Outcome.SUCCESS, null, null));
        store("r1", "u1", "s1");
        store("r2", "u2", "s2");
        account("u1", 0, 0, PRICE);
        account("u2", 0, 0, PRICE);
        account("u3", 1, 2_000, 0);
    }

    void reserve(int index, String user, String space, Outcome outcome, RejectionReason reason, String id) {
        put(index, attempt(index, ParkingBenchmark.RESERVE, user, space, 0, outcome, reason, id));
    }

    void deposit(int index, String user, long amount, Outcome outcome) {
        put(index, attempt(index, ParkingBenchmark.DEPOSIT, user, null, amount, outcome, null, null));
    }

    /** A reservation that was accepted at first. The audit named its outcome later, or never when it is PENDING. */
    void acceptReservation(int index, String user, String space, Outcome outcome, RejectionReason reason, Long after) {
        Attempt answered = attempt(index, ParkingBenchmark.RESERVE, user, space, 0, Outcome.PENDING, null, "job-" + index);
        put(index, new Attempt(answered.operation(), answered.record(), user, space, answered.correlationId(), outcome,
                reason, after == null ? null : answered.record().sentMillis() + after, true));
    }

    private void put(int index, Attempt attempt) {
        if (index < attempts.size()) {
            attempts.set(index, attempt);
        } else {
            attempts.add(attempt);
        }
    }

    private Attempt attempt(int index, BenchmarkOperation type, String user, String space, long amount, Outcome outcome,
            RejectionReason reason, String correlationId) {
        long sent = START + index * 1_000L;
        OperationRecord record = new OperationRecord(
                index, sent, sent + 5, 200, outcome, reason, 5, correlationId, 0);
        PlannedOperation operation = new PlannedOperation(index, type, 0, 0, amount, new UUID(0, index));
        return new Attempt(operation, record, user, space, correlationId, outcome, reason, sent + 5, true);
    }

    /** Removes the record of an operation, as if k6 had lost it. */
    void loseRecord(int index) {
        Attempt old = attempts.get(index);
        attempts.set(index, new Attempt(old.operation(), null, old.userId(), old.spaceId(), null, Outcome.UNKNOWN,
                null, null, true));
    }

    void store(String id, String user, String space) {
        reservations.add(new AuditReservation(id, user, "v-" + user, space, DATE, null));
        charges.add(new AuditCharge("c-" + id, user, id, PRICE));
    }

    void account(String user, long deposits, long deposited, long charged) {
        accounts.removeIf(account -> account.userId().equals(user));
        accounts.add(new AuditAccount(user, "v-" + user, OPENING, deposits, deposited, charged,
                OPENING + deposited - charged));
    }

    /** Reports the account, but without its amounts. */
    void hideAmounts(String user) {
        accounts.removeIf(account -> account.userId().equals(user));
        accounts.add(new AuditAccount(user, "v-" + user, null, null, null, null, null));
    }

    Evidence build() {
        List<SeededUser> users = IntStream.rangeClosed(1, workload.users()).mapToObj(i -> new SeededUser(
                "u" + i, Map.of("Authorization", "token-" + i), JsonNodeFactory.instance.objectNode(), OPENING))
                .toList();
        List<SeededSpace> spaces = IntStream.rangeClosed(1, 3).mapToObj(i -> new SeededSpace(
                JsonNodeFactory.instance.stringNode("s" + i), i, JsonNodeFactory.instance.objectNode())).toList();
        List<OperationRecord> records =
                attempts.stream().map(Attempt::record).filter(record -> record != null).toList();
        int iterations = workload.isRace() ? records.size() / 2 : records.size();
        LoadResult load = new LoadResult(START, records, 0,
                k6Finished ? new K6Summary(iterations + lostRecords, dropped, records.size(), 1) : null,
                new GeneratorUsage(k6Finished ? 0 : 137, null, null, 4, null, null, null, null, null),
                null);
        AuditStatus status = new AuditStatus("batch", settled, settled ? outstanding : 7, Instant.EPOCH, Instant.EPOCH, "test",
                DATE, auditPrice, "USD",
                new AuditTotals(reservations.size() + extraTotal,
                        chargeEvidence == ChargeEvidence.TRANSACTIONS ? charges.size() : 0, accounts.size(),
                        operations.size()),
                otherReservations, new AuditStatus.Evidence(chargeEvidence, balanceEvidence));
        AuditFacts audit = auditReadable
                ? new AuditFacts(status, Duration.ZERO, Duration.ZERO, settlement, reservations, charges, accounts,
                        operations) : null;
        return new Evidence(workload, Limits.PROPOSED, new SeededBatch(new Booking(true, DATE, PRICE), spaces, users),
                load, attempts, audit, auditReadable ? null : "The audit did not answer",
                new BoardState(Set.of("s1", "s2", "s3"), boardReserved), null);
    }
}
