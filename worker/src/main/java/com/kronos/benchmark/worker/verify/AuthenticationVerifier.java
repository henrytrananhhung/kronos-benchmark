package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.evidence.AuditAccount;
import com.kronos.benchmark.core.model.evidence.AuditSection;
import com.kronos.benchmark.core.model.evidence.BalanceEvidence;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.worker.model.AuditFacts;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CheckGroup;
import com.kronos.benchmark.worker.result.CheckRule;
import com.kronos.benchmark.worker.result.CheckStatus;
import com.kronos.benchmark.worker.result.EvidenceSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Judges requests that were sent on purpose without a valid login. Not part of the verdict of a run. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuthenticationVerifier {

    private static final CheckRule NO_TRACE = new CheckRule("authentication.no-trace", CheckGroup.AUTHENTICATION,
            "Requests without a valid login change nothing",
            "The audit shows only what the users with a valid login did", EvidenceSource.PARTICIPANT_REPORTED);

    private static CheckRule rule(BenchmarkOperation operation) {
        return new CheckRule("authentication." + operation.id(), CheckGroup.AUTHENTICATION,
                "The API for " + operation.plural() + " refuses a request without a valid login",
                "HTTP 401 or 403 without a login and with a changed one", EvidenceSource.OBSERVED);
    }

    /** For an API that needs no login on purpose. Nothing was sent. */
    public static Check notApplicable(BenchmarkOperation operation, String reason) {
        return rule(operation).result(CheckStatus.NOT_APPLICABLE, reason);
    }

    /**
     * @param probes  the requests to this API that were answered
     * @param problem why some of them are missing, or null. An accepted request stays a violation without the others
     */
    public static Check refusal(BenchmarkOperation operation, List<AuthenticationProbe> probes, String problem) {
        List<AuthenticationProbe> withoutLogin =
                probes.stream().filter(probe -> probe.login() != ProbeLogin.VALID).toList();
        String actual = probes.stream().map(AuthenticationProbe::describe).collect(Collectors.joining("; "));
        List<String> accepted = withoutLogin.stream().filter(AuthenticationProbe::isAccepted)
                .map(AuthenticationProbe::describe).toList();
        if (!accepted.isEmpty()) {
            return rule(operation).result(CheckStatus.FAIL, actual, accepted, "Check the login before doing anything. If "
                    + "this API is open on purpose, say so in the configuration with \"publicAccess\": true");
        }
        if (probes.size() < ProbeLogin.values().length) {
            return rule(operation).result(CheckStatus.INCOMPLETE, "Not completely tested. " + problem);
        }
        if (!withoutLogin.stream().allMatch(AuthenticationProbe::isRefused)) {
            return rule(operation).result(CheckStatus.INCOMPLETE, actual, List.of(),
                    "Answer with 401 or 403. Another answer does not show that the login was the reason");
        }
        boolean requestIsRight =
                probes.stream().anyMatch(probe -> probe.login() == ProbeLogin.VALID && probe.isAccepted());
        return requestIsRight ? rule(operation).result(CheckStatus.PASS, actual)
                : rule(operation).result(CheckStatus.INCOMPLETE, actual, List.of(),
                        "The same request with a valid login did not work either, so the refusal proves nothing");
    }

    /**
     * Looks for reservations, charges, deposits and background work of anybody but the users with a valid login.
     *
     * @param audit   null when it could not be read
     * @param problem why there is no audit, or null
     */
    public static Check noTrace(List<AuthenticationProbe> probes, AuditFacts audit, String problem) {
        if (audit == null) {
            return NO_TRACE.result(CheckStatus.INCOMPLETE, problem);
        }
        Set<String> mayReserve = users(probes, ParkingBenchmark.RESERVE);
        Set<String> mayDeposit = users(probes, ParkingBenchmark.DEPOSIT);
        List<String> offenders = new ArrayList<>();
        audit.reservations().stream().filter(item -> !mayReserve.contains(item.userId())).forEach(item ->
                offenders.add("reservation " + item.reservationId() + " of user " + item.userId()));
        audit.charges().stream().filter(item -> !mayReserve.contains(item.userId())).forEach(item ->
                offenders.add("charge " + item.chargeId() + " of user " + item.userId()));
        for (AuditAccount account : audit.accounts()) {
            if (isPositive(account.chargedMinor()) && !mayReserve.contains(account.userId())) {
                offenders.add("user " + account.userId() + " was charged " + account.chargedMinor());
            }
            if ((isPositive(account.depositCount()) || isPositive(account.depositMinor()))
                    && !mayDeposit.contains(account.userId())) {
                offenders.add("user " + account.userId() + " has a deposit of " + account.depositMinor());
            }
        }
        audit.operations().stream()
                .filter(item -> !mayReserve.contains(item.userId()) && !mayDeposit.contains(item.userId()))
                .forEach(item -> offenders.add("background work " + item.correlationId() + " of user " + item.userId()));
        return NO_TRACE.judge(audit.reservations().size() + " reservations, " + audit.charges().size() + " charges, "
                        + audit.operations().size() + " background operations", offenders, gaps(audit),
                "A refused request must not store anything. Check the login before the work");
    }

    /** Why the absence of a record proves nothing. */
    private static List<String> gaps(AuditFacts audit) {
        List<String> gaps = new ArrayList<>();
        if (!audit.status().settled()) {
            gaps.add("the application did not finish its work in time");
        }
        if (audit.status().outstanding() > 0) {
            gaps.add("the audit names open operations");
        }
        if (audit.status().totals().of(AuditSection.RESERVATIONS) != audit.reservations().size()
                || audit.status().totals().of(AuditSection.ACCOUNTS) != audit.accounts().size()
                || audit.status().totals().of(AuditSection.OPERATIONS) != audit.operations().size()) {
            gaps.add("the audit delivered fewer records than it announced");
        }
        if (audit.status().evidence().balances() == BalanceEvidence.UNAVAILABLE) {
            gaps.add("the audit reports no balances, so deposits cannot be seen");
        }
        return gaps;
    }

    private static Set<String> users(List<AuthenticationProbe> probes, BenchmarkOperation operation) {
        return probes.stream().filter(probe -> probe.login() == ProbeLogin.VALID && probe.operation().equals(operation))
                .map(AuthenticationProbe::userId).collect(Collectors.toSet());
    }

    private static boolean isPositive(Long value) {
        return value != null && value > 0;
    }
}
