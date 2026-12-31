package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.evidence.AuditAccount;
import com.kronos.benchmark.core.model.evidence.AuditCharge;
import com.kronos.benchmark.core.model.evidence.AuditReservation;
import com.kronos.benchmark.core.model.evidence.AuditSection;
import com.kronos.benchmark.core.model.evidence.BalanceEvidence;
import com.kronos.benchmark.core.model.evidence.ChargeEvidence;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.seed.SeededUser;
import com.kronos.benchmark.worker.result.Check;
import com.kronos.benchmark.worker.result.CheckGroup;
import com.kronos.benchmark.worker.result.CheckRule;
import com.kronos.benchmark.worker.result.CheckStatus;
import com.kronos.benchmark.worker.result.EvidenceSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Whether money moved exactly as the reservations and deposits say. All amounts are whole minor units. */
final class FinancialVerifier {

    private static final CheckRule PRICE = rule("price", "The price did not change",
            "The audit has the price of the seed", EvidenceSource.PARTICIPANT_REPORTED);
    private static final CheckRule ONE_CHARGE = rule("one-charge", "Every reservation is charged exactly once",
            "One charge at the booking price per reservation, and none without a reservation",
            EvidenceSource.PARTICIPANT_REPORTED);
    private static final CheckRule OPENING = rule("opening", "Accounts start with the seeded balance",
            "Opening balance of the audit equals the seed", EvidenceSource.PARTICIPANT_REPORTED);
    private static final CheckRule BALANCE = rule("balance", "Balances add up",
            "Opening + deposits - charges = closing, and the closing balance is never negative, for every account",
            EvidenceSource.PARTICIPANT_REPORTED);
    private static final CheckRule CHARGED_TOTAL = rule("charged-total", "Accounts are charged for their reservations",
            "Charged amount = price x reservations, for every account", EvidenceSource.PARTICIPANT_REPORTED);
    private static final CheckRule DEPOSITS = rule("deposits", "Every confirmed deposit is counted once",
            "For every user: confirmed <= stored <= confirmed + unknown, for number and sum", EvidenceSource.BOTH);

    private final Evidence evidence;
    private final long price;

    private FinancialVerifier(Evidence evidence) {
        this.evidence = evidence;
        this.price = evidence.batch().booking().priceMinor();
    }

    static List<Check> verify(Evidence evidence) {
        FinancialVerifier verifier = new FinancialVerifier(evidence);
        return List.of(
                verifier.withFacts(PRICE, verifier::price),
                verifier.withFacts(ONE_CHARGE, verifier::oneCharge),
                verifier.withBalances(OPENING, verifier::opening),
                verifier.withBalances(BALANCE, verifier::balance),
                verifier.withBalances(CHARGED_TOTAL, verifier::chargedTotal),
                verifier.withBalances(DEPOSITS, verifier::deposits));
    }

    private static CheckRule rule(String id, String description, String expected, EvidenceSource source) {
        return new CheckRule("financial." + id, CheckGroup.FINANCIAL, description, expected, source);
    }

    private Check withFacts(CheckRule rule, Function<CheckRule, Check> check) {
        return evidence.hasFacts() ? check.apply(rule) : rule.result(CheckStatus.INCOMPLETE, evidence.missingFacts());
    }

    private Check withBalances(CheckRule rule, Function<CheckRule, Check> check) {
        return withFacts(rule, checked -> {
            if (evidence.audit().status().evidence().balances() == BalanceEvidence.UNAVAILABLE) {
                return checked.result(CheckStatus.INCOMPLETE, "The application does not report balances");
            }
            Check result = check.apply(checked);
            List<String> gaps = evidence.audit().accounts().stream()
                    .filter(FinancialVerifier::hasGaps)
                    .map(account -> "user " + account.userId())
                    .toList();
            // A violation in one account stays proven when the amounts of another one are missing.
            return gaps.isEmpty() || result.status() == CheckStatus.FAIL ? result : checked.result(CheckStatus.INCOMPLETE,
                    "The audit promises balances, but amounts are missing", gaps, "Report all amounts of an account");
        });
    }

    private static boolean hasGaps(AuditAccount account) {
        return account.openingMinor() == null || account.depositCount() == null || account.depositMinor() == null
                || account.chargedMinor() == null || account.closingMinor() == null;
    }

    private Check price(CheckRule rule) {
        Long audited = evidence.audit().status().priceMinor();
        boolean same = audited != null && audited == price;
        return rule.result(same ? CheckStatus.PASS : CheckStatus.FAIL, "seed " + price + ", audit " + inWords(audited));
    }

    private Check oneCharge(CheckRule rule) {
        ChargeEvidence kind = evidence.audit().status().evidence().charges();
        if (kind == ChargeEvidence.UNAVAILABLE) {
            return rule.result(CheckStatus.INCOMPLETE, "The application does not report charges");
        }
        if (kind == ChargeEvidence.AGGREGATE) {
            return rule.result(CheckStatus.NOT_APPLICABLE,
                    "The application stores only a sum per account. It is checked by financial.charged-total");
        }
        if (noReservations() && evidence.audit().charges().isEmpty() && evidence.isComplete(AuditSection.CHARGES)) {
            return rule.result(CheckStatus.NOT_APPLICABLE,
                    "Not part of this workload: no reservation was planned, and the audit has no reservation or charge");
        }
        Map<String, List<AuditCharge>> charges = evidence.audit().charges().stream()
                .collect(Collectors.groupingBy(charge -> String.valueOf(charge.reservationId())));
        List<String> offenders = new ArrayList<>();
        List<String> withoutCharge = new ArrayList<>();
        List<String> withoutReservation = new ArrayList<>();
        for (AuditReservation reservation : evidence.audit().reservations()) {
            List<AuditCharge> own = charges.remove(reservation.reservationId());
            int count = own == null ? 0 : own.size();
            String text = "reservation " + reservation.reservationId() + " of user " + reservation.userId() + ": ";
            if (count == 0) {
                withoutCharge.add(text + "0 charges");
            } else if (count != 1) {
                offenders.add(text + count + " charges");
            } else if (own.getFirst().amountMinor() != price) {
                offenders.add(text + "charged " + inWords(own.getFirst().amountMinor()));
            } else if (!own.getFirst().userId().equals(reservation.userId())) {
                offenders.add(text + "charged to user " + own.getFirst().userId());
            }
        }
        charges.values().forEach(list -> list.forEach(charge ->
                withoutReservation.add(
                        "charge " + charge.chargeId() + " of user " + charge.userId() + ": no reservation")));
        // A missing record proves something only when the audit delivered all records of that kind.
        List<String> unproven = new ArrayList<>();
        (evidence.isComplete(AuditSection.CHARGES) ? offenders : unproven).addAll(withoutCharge);
        (evidence.isComplete(AuditSection.RESERVATIONS) ? offenders : unproven).addAll(withoutReservation);
        return rule.judge(evidence.audit().charges().size() + " charges for "
                + evidence.audit().reservations().size() + " reservations", offenders, unproven,
                "Store reservation and charge in one transaction, and make retries harmless");
    }

    private Check opening(CheckRule rule) {
        Map<String, Long> seeded = evidence.batch().users().stream()
                .collect(Collectors.toMap(SeededUser::userId, SeededUser::initialBalanceMinor));
        return rule.judge(accounts(), accountsThat(account ->
                account.openingMinor().equals(seeded.get(account.userId())) ? null
                        : "opening " + inWords(account.openingMinor()) + ", seeded " + seeded.get(account.userId())),
                "The opening balance must be the one from the seed");
    }

    private Check balance(CheckRule rule) {
        return rule.judge(accounts(), accountsThat(account -> {
            long expected = account.openingMinor() + account.depositMinor() - account.chargedMinor();
            if (expected != account.closingMinor()) {
                return "closing " + inWords(account.closingMinor()) + " instead of " + inWords(expected);
            }
            // Since definition version 3: a reservation without enough money must be refused, not charged.
            return account.closingMinor() < 0 ? "closing " + inWords(account.closingMinor()) : null;
        }), "A deposit or charge changed the balance without a record, or a reservation was charged without enough "
                + "money");
    }

    private Check chargedTotal(CheckRule rule) {
        if (noReservations() && completeAccounts().allMatch(account -> account.chargedMinor() == 0)) {
            return rule.result(CheckStatus.NOT_APPLICABLE,
                    "Not part of this workload: no reservation was planned, and no account was charged");
        }
        Map<String, Long> reservations = evidence.audit().reservations().stream()
                .collect(Collectors.groupingBy(AuditReservation::userId, Collectors.counting()));
        Function<AuditAccount, Long> expected =
                account -> price * reservations.getOrDefault(account.userId(), 0L);
        List<String> tooLittle = accountsThat(account -> account.chargedMinor() >= expected.apply(account) ? null
                : "charged " + inWords(account.chargedMinor()) + " instead of " + expected.apply(account));
        List<String> tooMuch = accountsThat(account -> account.chargedMinor() <= expected.apply(account) ? null
                : "charged " + inWords(account.chargedMinor()) + " instead of " + expected.apply(account));
        // A reservation that the audit did not deliver could explain a higher amount, but never a lower one.
        boolean complete = evidence.isComplete(AuditSection.RESERVATIONS);
        return rule.judge(accounts(), complete ? joined(tooLittle, tooMuch) : tooLittle,
                complete ? List.of() : tooMuch, "Only a stored reservation may be charged, and only once");
    }

    /** Number and sum of the deposits of one user. */
    private record Amount(long count, long sum) {

        private static final Amount NOTHING = new Amount(0, 0);

        private static Amount add(Amount left, Amount right) {
            return new Amount(left.count + right.count, left.sum + right.sum);
        }
    }

    private Check deposits(CheckRule rule) {
        if (evidence.excludes(ParkingBenchmark.DEPOSIT)
                && completeAccounts().allMatch(account -> account.depositCount() == 0 && account.depositMinor() == 0)) {
            return rule.result(CheckStatus.NOT_APPLICABLE,
                    "Not part of this workload: no deposit was planned, and no account has one");
        }
        Map<String, Amount> confirmed = new HashMap<>();
        Map<String, Amount> possible = new HashMap<>();
        evidence.of(ParkingBenchmark.DEPOSIT).forEach(attempt -> {
            Amount one = new Amount(1, attempt.operation().amountMinor());
            if (attempt.succeeded()) {
                confirmed.merge(attempt.userId(), one, Amount::add);
            }
            if (attempt.succeeded() || attempt.uncertain()) {
                possible.merge(attempt.userId(), one, Amount::add);
            }
        });
        List<String> tooFew = accountsThat(account -> {
            Amount low = confirmed.getOrDefault(account.userId(), Amount.NOTHING);
            return account.depositCount() >= low.count() && account.depositMinor() >= low.sum() ? null
                    : stored(account) + ", but " + low.count() + " confirmed (" + low.sum() + ")";
        });
        List<String> tooMany = accountsThat(account -> {
            Amount high = possible.getOrDefault(account.userId(), Amount.NOTHING);
            return account.depositCount() <= high.count() && account.depositMinor() <= high.sum() ? null
                    : stored(account) + ", but at most " + high.count() + " requested (" + high.sum() + ")";
        });
        long count = confirmed.values().stream().mapToLong(Amount::count).sum();
        String actual = count + " confirmed, "
                + completeAccounts().mapToLong(AuditAccount::depositCount).sum() + " stored";
        boolean allKnown = evidence.knowsAllRequests();
        return rule.judge(actual, allKnown ? joined(tooFew, tooMany) : tooFew, allKnown ? List.of() : tooMany,
                "Store the deposit before answering, and count a repeated request only once");
    }

    /** No reservation was planned, and the complete audit shows that none was made. */
    private boolean noReservations() {
        return evidence.excludes(ParkingBenchmark.RESERVE) && evidence.audit().reservations().isEmpty()
                && evidence.isComplete(AuditSection.RESERVATIONS);
    }

    private static String stored(AuditAccount account) {
        return account.depositCount() + " stored (" + inWords(account.depositMinor()) + ")";
    }

    /** An amount for a reader: "1000 below zero" instead of a minus, which is easily overlooked in a long list. */
    private static String inWords(Long minor) {
        return minor == null || minor >= 0 ? String.valueOf(minor) : String.valueOf(minor).substring(1) + " below zero";
    }

    private String accounts() {
        return completeAccounts().count() + " accounts compared";
    }

    private Stream<AuditAccount> completeAccounts() {
        return evidence.audit().accounts().stream().filter(account -> !hasGaps(account));
    }

    private static List<String> joined(List<String> first, List<String> second) {
        return Stream.concat(first.stream(), second.stream()).toList();
    }

    /** Collects the complete accounts for which the test returns a problem. */
    private List<String> accountsThat(Function<AuditAccount, String> test) {
        List<String> offenders = new ArrayList<>();
        completeAccounts().forEach(account -> {
            String problem = test.apply(account);
            if (problem != null) {
                offenders.add("user " + account.userId() + ": " + problem);
            }
        });
        return offenders;
    }
}
