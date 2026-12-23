package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.evidence.AuditAccount;
import com.kronos.benchmark.core.model.evidence.AuditSection;
import com.kronos.benchmark.core.model.evidence.AuditStatus.BalanceEvidence;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.worker.model.AuditFacts;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.Check.Rule;
import com.kronos.benchmark.worker.result.Check.Status;
import com.kronos.benchmark.worker.result.CheckGroup;
import com.kronos.benchmark.worker.result.EvidenceSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;

/** Judges requests that were sent on purpose without a valid login. Not part of the verdict of a run. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuthenticationVerifier {

    private static final Rule NO_TRACE = new Rule("authentication.no-trace", CheckGroup.AUTHENTICATION,
            "Requests without a valid login change nothing",
            "The audit shows only what the users with a valid login did", EvidenceSource.PARTICIPANT_REPORTED);

    /** How a request says who sends it. */
    @RequiredArgsConstructor
    public enum Login {
        MISSING("without a login"),
        INVALID("with a changed login"),
        /** Shows that the request itself is right, so that a refusal of the others has only one reason. */
        VALID("with a valid login");

        private final String words;
    }

    /**
     * One request and its answer. Every request has a user of its own.
     *
     * @param status 0 when there was no answer
     */
    public record Probe(BenchmarkOperation operation, Login login, String userId, int status, Outcome outcome) {

        private boolean isRefused() {
            return status == 401 || status == 403;
        }

        private boolean isAccepted() {
            return !isRefused() && (outcome == Outcome.SUCCESS || outcome == Outcome.PENDING);
        }

        private String describe() {
            String answer = status == 0 ? "no answer" : "HTTP " + status;
            return login.words + ": " + answer
                    + (isAccepted() ? outcome == Outcome.PENDING ? ", accepted" : ", successful" : "");
        }
    }

    private static Rule rule(BenchmarkOperation operation) {
        return new Rule("authentication." + operation.id(), CheckGroup.AUTHENTICATION,
                "The API for " + operation.plural() + " refuses a request without a valid login",
                "HTTP 401 or 403 without a login and with a changed one", EvidenceSource.OBSERVED);
    }

    /** For an API that needs no login on purpose. Nothing was sent. */
    public static Check notApplicable(BenchmarkOperation operation, String reason) {
        return rule(operation).result(Status.NOT_APPLICABLE, reason);
    }

    /**
     * @param probes  the requests to this API that were answered
     * @param problem why some of them are missing, or null. An accepted request stays a violation without the others
     */
    public static Check refusal(BenchmarkOperation operation, List<Probe> probes, String problem) {
        List<Probe> withoutLogin = probes.stream().filter(probe -> probe.login() != Login.VALID).toList();
        String actual = probes.stream().map(Probe::describe).collect(Collectors.joining("; "));
        List<String> accepted = withoutLogin.stream().filter(Probe::isAccepted).map(Probe::describe).toList();
        if (!accepted.isEmpty()) {
            return rule(operation).result(Status.FAIL, actual, accepted, "Check the login before doing anything. If "
                    + "this API is open on purpose, say so in the configuration with \"publicAccess\": true");
        }
        if (probes.size() < Login.values().length) {
            return rule(operation).result(Status.INCOMPLETE, "Not completely tested. " + problem);
        }
        if (!withoutLogin.stream().allMatch(Probe::isRefused)) {
            return rule(operation).result(Status.INCOMPLETE, actual, List.of(),
                    "Answer with 401 or 403. Another answer does not show that the login was the reason");
        }
        boolean requestIsRight = probes.stream().anyMatch(probe -> probe.login() == Login.VALID && probe.isAccepted());
        return requestIsRight ? rule(operation).result(Status.PASS, actual)
                : rule(operation).result(Status.INCOMPLETE, actual, List.of(),
                        "The same request with a valid login did not work either, so the refusal proves nothing");
    }

    /**
     * Looks for reservations, charges, deposits and background work of anybody but the users with a valid login.
     *
     * @param audit   null when it could not be read
     * @param problem why there is no audit, or null
     */
    public static Check noTrace(List<Probe> probes, AuditFacts audit, String problem) {
        if (audit == null) {
            return NO_TRACE.result(Status.INCOMPLETE, problem);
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

    private static Set<String> users(List<Probe> probes, BenchmarkOperation operation) {
        return probes.stream().filter(probe -> probe.login() == Login.VALID && probe.operation().equals(operation))
                .map(Probe::userId).collect(Collectors.toSet());
    }

    private static boolean isPositive(Long value) {
        return value != null && value > 0;
    }
}
