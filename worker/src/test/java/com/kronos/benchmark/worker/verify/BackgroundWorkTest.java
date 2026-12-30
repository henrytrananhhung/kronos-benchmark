package com.kronos.benchmark.worker.verify;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.evidence.AuditOperation;
import com.kronos.benchmark.core.model.evidence.AuditStatus;
import com.kronos.benchmark.core.model.evidence.AuditTotals;
import com.kronos.benchmark.core.model.evidence.BalanceEvidence;
import com.kronos.benchmark.core.model.evidence.ChargeEvidence;
import com.kronos.benchmark.core.model.evidence.FinalOutcome;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Verdict;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.run.WorkloadType;
import com.kronos.benchmark.worker.TestData;
import com.kronos.benchmark.worker.load.GeneratorUsage;
import com.kronos.benchmark.worker.load.K6Summary;
import com.kronos.benchmark.worker.load.LoadResult;
import com.kronos.benchmark.worker.load.OperationRecord;
import com.kronos.benchmark.worker.model.AuditFacts;
import com.kronos.benchmark.worker.model.Limits;
import com.kronos.benchmark.worker.model.SeededBatch;
import com.kronos.benchmark.worker.plan.OperationPlanner;
import com.kronos.benchmark.worker.plan.PlannedOperation;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CheckStatus;
import com.kronos.benchmark.worker.result.Metrics;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Requests that were accepted first, and what the audit says about them later. */
class BackgroundWorkTest {

    private static final long START = Instant.parse("2026-12-17T10:00:00Z").toEpochMilli();
    /** When the application answered the last audit status. */
    private static final Instant ASKED = Instant.ofEpochMilli(START + 60_000);
    private static final String MATCHED = "reconciliation.operations-match";
    private static final String PENDING = "reconciliation.pending";
    private static final Workload TRIAL =
            new Workload("trial", WorkloadType.SUSTAINED, 5, 80, 10, 2, 0, 10, 5, 5, null);

    /** Both operations get their ID from the answer. */
    private final ParticipantConfiguration configuration = new ConfigurationReader().read(TestData.text("mock-async")
            .replace("{ \"from\": \"request\" }", "{ \"from\": \"response.body\", \"path\": \"/requestId\" }"))
            .configuration();
    private final SeededBatch batch = TestData.batch(5, 80);
    private final List<PlannedOperation> plan =
            new OperationPlanner("batch-1", TRIAL, ParkingBenchmark.OPERATIONS, 1_000, 1).plan();
    private final List<OperationRecord> records = new ArrayList<>();
    private final List<AuditOperation> audited = new ArrayList<>();

    private PlannedOperation planned(BenchmarkOperation type, int number) {
        return plan.stream().filter(item -> item.type().equals(type)).skip(number).findFirst().orElseThrow();
    }

    /** The application accepts this operation, and the audit describes it correctly one second later. */
    private AuditOperation accept(PlannedOperation operation, String id) {
        long sent = START + operation.index() * 100L;
        records.add(new OperationRecord(operation.index(), sent, sent + 10, 202, Outcome.PENDING, null, 10, id, 0));
        boolean reservation = operation.type().equals(ParkingBenchmark.RESERVE);
        return new AuditOperation(id, reservation ? "RESERVE" : "DEPOSIT", batch.users().get(operation.user()).userId(),
                reservation ? batch.spaces().get(operation.space()).key() : null,
                reservation ? null : operation.amountMinor(), FinalOutcome.SUCCESS, null, null,
                Instant.ofEpochMilli(sent + 1_000));
    }

    private Evidence evidence() {
        AuditStatus status = new AuditStatus("batch-1", true, 0, ASKED, ASKED, "test", LocalDate.of(2026, 12, 17),
                1_000L, "USD", new AuditTotals(0, 0, 0, audited.size()), 0,
                new AuditStatus.Evidence(ChargeEvidence.TRANSACTIONS, BalanceEvidence.AVAILABLE));
        AuditFacts audit = TestData.facts(status, Duration.ZERO, audited);
        LoadResult load = new LoadResult(START, records, 0,
                new K6Summary(records.size(), 0, records.size(), 1), new GeneratorUsage(0, null, null, 4, null, null, null, null, null), null);
        List<Attempt> attempts = new EvidenceBuilder(configuration, TRIAL, batch).attempts(plan, load, audit);
        return new Evidence(TRIAL, Limits.PROPOSED, batch, load, attempts, audit, null, null, "not read");
    }

    private Check check(String id) {
        return Verifier.verify(evidence(), 0).checks().stream().filter(check -> check.id().equals(id)).findFirst()
                .orElseThrow(() -> new AssertionError("There is no check " + id));
    }

    private Attempt attempt(PlannedOperation operation) {
        return evidence().attempts().stream().filter(item -> item.operation().equals(operation)).findFirst()
                .orElseThrow();
    }

    private static AuditOperation with(AuditOperation entry, String type, String user, String space, Long amount) {
        return new AuditOperation(entry.correlationId(), type, user, space, amount, entry.outcome(), entry.reason(),
                null, entry.completedAt());
    }

    private static AuditOperation with(AuditOperation entry, FinalOutcome outcome) {
        return new AuditOperation(entry.correlationId(), entry.type(), entry.userId(), entry.spaceId(),
                entry.amountMinor(), outcome, null, null, entry.completedAt());
    }

    private static AuditOperation with(AuditOperation entry, Instant completedAt) {
        return new AuditOperation(entry.correlationId(), entry.type(), entry.userId(), entry.spaceId(),
                entry.amountMinor(), entry.outcome(), null, null, completedAt);
    }

    static Stream<Arguments> wrongEntries() {
        UnaryOperator<AuditOperation> type =
                entry -> with(entry, "DEPOSIT", entry.userId(), entry.spaceId(), entry.amountMinor());
        UnaryOperator<AuditOperation> user =
                entry -> with(entry, entry.type(), "somebody", entry.spaceId(), entry.amountMinor());
        UnaryOperator<AuditOperation> space =
                entry -> with(entry, entry.type(), entry.userId(), "another-space", entry.amountMinor());
        UnaryOperator<AuditOperation> amount =
                entry -> with(entry, entry.type(), entry.userId(), entry.spaceId(), 77L);
        return Stream.of(Arguments.of("type", ParkingBenchmark.RESERVE, type),
                Arguments.of("user", ParkingBenchmark.RESERVE, user),
                Arguments.of("space", ParkingBenchmark.RESERVE, space),
                Arguments.of("user of a deposit", ParkingBenchmark.DEPOSIT, user),
                Arguments.of("amount of a deposit", ParkingBenchmark.DEPOSIT, amount));
    }

    @ParameterizedTest(name = "another {0}")
    @MethodSource("wrongEntries")
    @DisplayName("an entry that describes another operation is a proven violation and confirms nothing")
    void wrongAssociation(String name, BenchmarkOperation type, UnaryOperator<AuditOperation> mistake) {
        PlannedOperation operation = planned(type, 0);
        audited.add(mistake.apply(accept(operation, "job-1")));

        assertThat(attempt(operation).outcome()).isEqualTo(Outcome.PENDING);
        assertThat(check(MATCHED).status()).isEqualTo(CheckStatus.FAIL);
        assertThat(check(MATCHED).offenders()).singleElement().asString().contains("job-1");
        assertThat(check(PENDING).status()).isEqualTo(CheckStatus.INCOMPLETE);
        assertThat(Verifier.verdict(Verifier.verify(evidence(), 0).checks())).isEqualTo(Verdict.FAIL);
        assertThat(Matcher.match(evidence()).reservations().byId()).isZero();
    }

    @Test
    @DisplayName("different entries for one ID prove nothing, and none of them is chosen")
    void contradictingEntries() {
        PlannedOperation operation = planned(ParkingBenchmark.RESERVE, 0);
        AuditOperation entry = accept(operation, "job-1");
        audited.addAll(List.of(entry, with(entry, FinalOutcome.FAILED)));

        assertThat(attempt(operation).outcome()).isEqualTo(Outcome.PENDING);
        assertThat(check(MATCHED).status()).isEqualTo(CheckStatus.INCOMPLETE);
        assertThat(check(PENDING).status()).isEqualTo(CheckStatus.INCOMPLETE);
    }

    @Test
    @DisplayName("one ID for two requests proves nothing about either of them")
    void sharedId() {
        PlannedOperation first = planned(ParkingBenchmark.RESERVE, 0);
        PlannedOperation second = planned(ParkingBenchmark.RESERVE, 1);
        audited.add(accept(first, "job-1"));
        accept(second, "job-1");

        assertThat(attempt(first).outcome()).isEqualTo(Outcome.PENDING);
        assertThat(attempt(second).outcome()).isEqualTo(Outcome.PENDING);
        assertThat(check(MATCHED).status()).isEqualTo(CheckStatus.INCOMPLETE);
    }

    @Test
    @DisplayName("the same entry twice, missing optional fields and separate numbers for each type are no mistakes")
    void harmlessDifferences() {
        PlannedOperation reservation = planned(ParkingBenchmark.RESERVE, 0);
        PlannedOperation deposit = planned(ParkingBenchmark.DEPOSIT, 0);
        AuditOperation first = accept(reservation, "1");
        AuditOperation second = accept(deposit, "1");
        audited.addAll(List.of(first, first, with(second, second.type(), second.userId(), null, null)));

        assertThat(attempt(reservation).outcome()).isEqualTo(Outcome.SUCCESS);
        assertThat(attempt(deposit).outcome()).isEqualTo(Outcome.SUCCESS);
        assertThat(check(MATCHED).status()).isEqualTo(CheckStatus.PASS);
        assertThat(check(PENDING).status()).isEqualTo(CheckStatus.PASS);
    }

    @Test
    @DisplayName("an entry that belongs to no accepted request is mentioned and confirms nothing")
    void unrelatedEntry() {
        PlannedOperation known = planned(ParkingBenchmark.RESERVE, 0);
        PlannedOperation forgotten = planned(ParkingBenchmark.RESERVE, 1);
        audited.add(accept(known, "job-1"));
        AuditOperation entry = accept(forgotten, "job-2");
        audited.add(new AuditOperation("job-3", entry.type(), entry.userId(), entry.spaceId(), null, entry.outcome(),
                null, null, entry.completedAt()));

        assertThat(attempt(forgotten).outcome()).isEqualTo(Outcome.PENDING);
        assertThat(check(MATCHED).status()).isEqualTo(CheckStatus.PASS);
        assertThat(check(MATCHED).actual()).contains("1 other entry");
        assertThat(check(PENDING).status()).isEqualTo(CheckStatus.INCOMPLETE);
    }

    @ParameterizedTest(name = "{0} ms after the start of the load")
    @ValueSource(longs = {-86_400_000, -5_000, 70_000})
    @DisplayName("an impossible completion time is not used, but the outcome counts")
    void impossibleTime(long completed) {
        PlannedOperation operation = planned(ParkingBenchmark.RESERVE, 0);
        audited.add(with(accept(operation, "job-1"), Instant.ofEpochMilli(START + completed)));

        assertThat(attempt(operation).outcome()).isEqualTo(Outcome.SUCCESS);
        assertThat(attempt(operation).finalMillis()).isNull();
        assertThat(check(MATCHED).status()).isEqualTo(CheckStatus.INCOMPLETE);
        assertThat(check(PENDING).status()).isEqualTo(CheckStatus.PASS);
    }

    @Test
    @DisplayName("a time in whole seconds may lie just before the request, and counts as the moment of sending")
    void wholeSeconds() {
        PlannedOperation operation = planned(ParkingBenchmark.RESERVE, 0);
        long sent = START + operation.index() * 100L;
        audited.add(with(accept(operation, "job-1"), Instant.ofEpochMilli(sent - 900)));

        assertThat(attempt(operation).finalMillis()).isEqualTo(sent);
        assertThat(check(MATCHED).status()).isEqualTo(CheckStatus.PASS);
    }

    @ParameterizedTest(name = "completed {0} ms after the start")
    @ValueSource(longs = {-86_400_000, -800, 0, 500, 70_000})
    @DisplayName("open work is never negative, whatever time the application reports")
    void neverNegative(long completed) {
        // Sent in the second second, so that an earlier completion would make the first one negative.
        plan.stream().filter(item -> item.type().equals(ParkingBenchmark.RESERVE) && item.index() >= 10)
                .forEach(item -> audited.add(
                        with(accept(item, "job-" + item.index()), Instant.ofEpochMilli(START + completed))));

        Metrics metrics = Verifier.verify(evidence(), 0).metrics();

        assertThat(metrics.series()).extracting(Metrics.Second::outstanding).allMatch(open -> open >= 0);
    }

    @Test
    @DisplayName("finished and open at the same time is missing evidence, and a proven violation stays one")
    void contradictingStatus() {
        Scenario run = new Scenario();
        run.outstanding = 5;
        assertThat(run.build().hasFacts()).isTrue();
        assertThat(status(run, "reconciliation.settled")).isEqualTo(CheckStatus.INCOMPLETE);
        assertThat(Verifier.verdict(Verifier.verify(run.build(), 0).checks())).isEqualTo(Verdict.INCOMPLETE);

        run.store("r3", "u3", "s1");
        assertThat(status(run, "reservation.unique-space")).isEqualTo(CheckStatus.FAIL);
        assertThat(Verifier.verdict(Verifier.verify(run.build(), 0).checks())).isEqualTo(Verdict.FAIL);
    }

    private static CheckStatus status(Scenario run, String id) {
        return Verifier.verify(run.build(), 0).checks().stream().filter(check -> check.id().equals(id)).findFirst()
                .orElseThrow().status();
    }
}
