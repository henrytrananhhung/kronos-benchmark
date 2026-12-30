package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.evidence.AuditAccount;
import com.kronos.benchmark.core.model.evidence.AuditSection;
import com.kronos.benchmark.core.model.evidence.AuditStatus;
import com.kronos.benchmark.core.model.evidence.BalanceEvidence;
import com.kronos.benchmark.core.model.evidence.ChargeEvidence;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.seed.SeededUser;
import com.kronos.benchmark.worker.load.LoadResult;
import com.kronos.benchmark.worker.model.AuditFacts;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CheckGroup;
import com.kronos.benchmark.worker.result.CheckRule;
import com.kronos.benchmark.worker.result.CheckStatus;
import com.kronos.benchmark.worker.result.EvidenceSource;
import com.kronos.benchmark.worker.verify.BackgroundWork.Found;
import com.kronos.benchmark.worker.verify.BackgroundWork.Request;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Whether the evidence itself is complete. Gaps lead to INCOMPLETE, never to PASS. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ReconciliationVerifier {

    private static final CheckRule RECORDS = rule("records", "k6 recorded every operation once",
            "One record per finished operation, and no index twice", EvidenceSource.OBSERVED);
    private static final CheckRule SETTLED = rule("settled", "The application finished its work",
            "The audit reports that nothing is open", EvidenceSource.PARTICIPANT_REPORTED);
    private static final CheckRule AUDIT_COMPLETE = rule("audit-complete", "The audit is complete",
            "The pages have as many records as the totals, and exactly the seeded users",
            EvidenceSource.PARTICIPANT_REPORTED);
    private static final CheckRule PENDING = rule("pending", "Every accepted operation has a final outcome",
            "The audit explains every operation that was answered with PENDING", EvidenceSource.BOTH);

    private static final CheckRule MATCHED = rule("operations-match", "Background work belongs to the requests we sent",
            "Every entry names the type, user, space and amount of the request with its ID, and a possible time",
            EvidenceSource.BOTH);

    private static final CheckRule EXCLUDED = rule("excluded-untouched", "Operations outside the workload left no trace",
            "No reservation and no charge when no reservation was planned, no deposit when no deposit was planned",
            EvidenceSource.PARTICIPANT_REPORTED);

    /** @param invalidIndexes records with a repeated or unknown index */
    static List<Check> verify(Evidence evidence, long invalidIndexes) {
        List<Check> checks = new ArrayList<>(List.of(records(evidence, invalidIndexes), settled(evidence),
                auditComplete(evidence), pending(evidence)));
        // Without background work there is nothing to connect, and a missing entry is judged by the rule before.
        if (evidence.hasFacts() && !evidence.audit().operations().isEmpty()
                && evidence.attempts().stream().anyMatch(Attempt::accepted)) {
            checks.add(operationsMatch(evidence));
        }
        if (evidence.excludes(ParkingBenchmark.RESERVE) || evidence.excludes(ParkingBenchmark.DEPOSIT)) {
            checks.add(excludedUntouched(evidence));
        }
        return checks;
    }

    /**
     * An excluded operation is not tested, but the application must not do it on its own. Reads of the parking spaces
     * cannot leave a trace, so only reservations, charges and deposits are looked at.
     */
    private static Check excludedUntouched(Evidence evidence) {
        if (!evidence.hasFacts()) {
            return EXCLUDED.result(CheckStatus.INCOMPLETE, evidence.missingFacts());
        }
        AuditFacts audit = evidence.audit();
        List<String> offenders = new ArrayList<>();
        List<String> unproven = new ArrayList<>();
        List<String> parts = new ArrayList<>();
        boolean balances = audit.status().evidence().balances() != BalanceEvidence.UNAVAILABLE;
        if (evidence.excludes(ParkingBenchmark.RESERVE)) {
            parts.add(audit.reservations().size() + " reservations, " + audit.charges().size() + " charges");
            audit.reservations().forEach(reservation -> offenders.add("reservation " + reservation.reservationId()
                    + " of user " + reservation.userId() + ", although no reservation was planned"));
            audit.charges().forEach(charge -> offenders.add("charge " + charge.chargeId() + " of user "
                    + charge.userId() + ", although no reservation was planned"));
            audit.accounts().stream().filter(account -> account.chargedMinor() != null && account.chargedMinor() > 0)
                    .forEach(account -> offenders.add("user " + account.userId() + " was charged "
                            + account.chargedMinor() + ", although no reservation was planned"));
            if (!evidence.isComplete(AuditSection.RESERVATIONS)) {
                unproven.add("the audit delivered fewer reservations than it announced");
            }
            if (audit.status().evidence().charges() == ChargeEvidence.UNAVAILABLE && !balances) {
                unproven.add("the audit reports neither charges nor balances");
            }
        }
        if (evidence.excludes(ParkingBenchmark.DEPOSIT)) {
            long deposits = audit.accounts().stream()
                    .filter(account -> account.depositCount() != null).mapToLong(AuditAccount::depositCount).sum();
            parts.add(deposits + " deposits");
            audit.accounts().stream().filter(account -> account.depositCount() != null && account.depositCount() > 0)
                    .forEach(account -> offenders.add("user " + account.userId() + " has " + account.depositCount()
                            + " deposits, although no deposit was planned"));
            if (!balances) {
                unproven.add("the audit reports no balances, so deposits cannot be counted");
            }
        }
        return EXCLUDED.judge(String.join(", ", parts), offenders, unproven,
                "Only requests of Kronos may create reservations, charges and deposits during the test");
    }

    private static CheckRule rule(String id, String description, String expected, EvidenceSource source) {
        return new CheckRule("reconciliation." + id, CheckGroup.RECONCILIATION, description, expected, source);
    }

    private static Check records(Evidence evidence, long invalidIndexes) {
        LoadResult load = evidence.load();
        if (load.summary() == null) {
            return RECORDS.result(CheckStatus.INCOMPLETE, "k6 ended early with exit code " + load.usage().k6ExitCode()
                    + ", " + load.records().size() + " records");
        }
        long expected = evidence.finishedRequests();
        long missing = evidence.attempts().stream().filter(attempt -> attempt.record() == null).count();
        boolean complete = expected == load.records().size() && missing == 0 && invalidIndexes == 0
                && load.unreadableLines() == 0;
        return RECORDS.result(complete ? CheckStatus.PASS : CheckStatus.INCOMPLETE,
                load.records().size() + " records for " + expected + " finished operations, " + missing + " missing, "
                        + invalidIndexes + " invalid, " + load.unreadableLines() + " unreadable");
    }

    private static Check settled(Evidence evidence) {
        if (!evidence.hasFacts()) {
            return SETTLED.result(CheckStatus.INCOMPLETE, evidence.missingFacts());
        }
        AuditStatus status = evidence.audit().status();
        if (status.outstanding() > 0) {
            return SETTLED.result(CheckStatus.INCOMPLETE, "The audit says settled, and also " + status.outstanding()
                    + " open operations", List.of(), "Report settled only when no operation is open");
        }
        return SETTLED.result(CheckStatus.PASS, "Settled at " + status.snapshotAt());
    }

    private static Check auditComplete(Evidence evidence) {
        if (!evidence.hasFacts()) {
            return AUDIT_COMPLETE.result(CheckStatus.INCOMPLETE, evidence.missingFacts());
        }
        AuditFacts audit = evidence.audit();
        List<String> offenders = new ArrayList<>();
        compare(audit, AuditSection.RESERVATIONS, audit.reservations().size(), offenders);
        if (audit.status().evidence().charges() == ChargeEvidence.TRANSACTIONS) {
            compare(audit, AuditSection.CHARGES, audit.charges().size(), offenders);
        }
        compare(audit, AuditSection.ACCOUNTS, audit.accounts().size(), offenders);
        compare(audit, AuditSection.OPERATIONS, audit.operations().size(), offenders);

        Set<String> audited = new HashSet<>(audit.accounts().stream().map(AuditAccount::userId).toList());
        Set<String> seeded = new HashSet<>(evidence.batch().users().stream().map(SeededUser::userId).toList());
        if (!audited.equals(seeded)) {
            offenders.add("accounts: not the same users as in the seed");
        }
        if (audited.size() != audit.accounts().size()) {
            offenders.add("accounts: a user appears twice");
        }
        return AUDIT_COMPLETE.result(offenders.isEmpty() ? CheckStatus.PASS : CheckStatus.INCOMPLETE,
                audit.reservations().size() + " reservations, " + audit.charges().size() + " charges, "
                        + audit.accounts().size() + " accounts, " + audit.operations().size() + " operations",
                offenders, offenders.isEmpty() ? null : "Read all pages from one unchanged state");
    }

    private static void compare(AuditFacts audit, AuditSection section, int found, List<String> offenders) {
        long total = audit.status().totals().of(section);
        if (total != found) {
            offenders.add(section.key() + ": total " + total + ", but " + found + " records");
        }
    }

    /**
     * An entry that names another operation under the ID of a request is a proven mistake. Entries that contradict each
     * other, or times that cannot be true, only mean that we do not know.
     */
    private static Check operationsMatch(Evidence evidence) {
        List<Attempt> accepted = evidence.attempts().stream().filter(Attempt::accepted).toList();
        BackgroundWork work =
                new BackgroundWork(evidence.audit().operations(), accepted.stream().map(Request::of).toList());
        List<String> wrong = new ArrayList<>();
        List<String> unproven = new ArrayList<>();
        long confirmed = 0;
        for (Attempt attempt : accepted) {
            Found found = work.find(Request.of(attempt));
            String text = attempt.describe() + ", but " + found.detail();
            switch (found.match()) {
                case WRONG -> wrong.add(text);
                case AMBIGUOUS -> unproven.add(text);
                case CONFIRMED -> {
                    confirmed++;
                    if (attempt.finalMillis() == null) {
                        unproven.add(attempt.describe() + ", but " + found.entry().completedAt()
                                + " cannot be the time of its completion");
                    }
                }
                case MISSING -> {
                    // Judged by the rule about pending operations.
                }
            }
        }
        long unrelated = work.unrelated();
        String others = unrelated == 0 ? "" : ", " + unrelated + " other " + (unrelated == 1 ? "entry" : "entries");
        return MATCHED.judge(confirmed + " of " + accepted.size() + " accepted operations found" + others, wrong,
                unproven, "Store the ID together with the request, and report both from the same record");
    }

    private static Check pending(Evidence evidence) {
        long accepted = evidence.attempts().stream().filter(Attempt::accepted).count();
        if (accepted == 0) {
            return PENDING.result(CheckStatus.NOT_APPLICABLE, "All answers were final");
        }
        List<String> open = evidence.attempts().stream()
                .filter(attempt -> attempt.outcome() == Outcome.PENDING).map(Attempt::describe).toList();
        return PENDING.result(open.isEmpty() ? CheckStatus.PASS : CheckStatus.INCOMPLETE,
                accepted + " accepted, " + open.size() + " without a final outcome", open,
                open.isEmpty() ? null : "List every accepted operation in the audit section \"operations\"");
    }
}
