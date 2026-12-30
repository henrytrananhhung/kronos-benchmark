package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.evidence.AuditAccount;
import com.kronos.benchmark.core.model.evidence.AuditReservation;
import com.kronos.benchmark.core.model.evidence.FinalOutcome;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.worker.result.Matching;
import com.kronos.benchmark.worker.result.MatchingSummary;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * Says how exactly each confirmed operation could be linked to a stored fact. This describes the evidence. It is not a
 * rule, because repeated users, spaces and amounts are normal.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class Matcher {

    private enum Level {
        BY_ID,
        BY_REQUEST,
        AMBIGUOUS,
        MISSING
    }

    /** Returns null when there are no facts to compare with. */
    static MatchingSummary match(Evidence evidence) {
        return evidence.hasFacts() ? new MatchingSummary(reservations(evidence), deposits(evidence)) : null;
    }

    private static Matching reservations(Evidence evidence) {
        Set<String> ids = new HashSet<>();
        Set<String> requests = new HashSet<>();
        for (AuditReservation stored : evidence.audit().reservations()) {
            String request = key(stored.userId(), stored.spaceId());
            requests.add(request);
            Stream.of(stored.reservationId(), String.valueOf(stored.correlationId()))
                    .forEach(id -> ids.add(key(id, request)));
        }
        Set<String> background = backgroundWork(evidence);
        Map<String, Long> candidates = possible(evidence, ParkingBenchmark.RESERVE)
                .collect(Collectors.groupingBy(item -> key(item.userId(), item.spaceId()), Collectors.counting()));
        return count(confirmed(evidence, ParkingBenchmark.RESERVE).map(attempt -> {
            String request = key(attempt.userId(), attempt.spaceId());
            if (!requests.contains(request)) {
                return Level.MISSING;
            }
            String id = attempt.correlationId();
            if (id != null && (ids.contains(key(id, request)) || background.contains(backgroundKey(attempt)))) {
                return Level.BY_ID;
            }
            return candidates.get(request) == 1 ? Level.BY_REQUEST : Level.AMBIGUOUS;
        }));
    }

    /** The audit has only number and sum of deposits per user. Only background operations have an ID for each deposit. */
    private static Matching deposits(Evidence evidence) {
        Set<String> background = backgroundWork(evidence);
        Map<String, Long> sameAmount = possible(evidence, ParkingBenchmark.DEPOSIT)
                .collect(Collectors.groupingBy(Matcher::userAndAmount, Collectors.counting()));
        Map<String, AuditAccount> accounts = evidence.audit().accounts().stream()
                .collect(Collectors.toMap(AuditAccount::userId, account -> account, (first, second) -> first));
        Map<String, List<Attempt>> byUser = confirmed(evidence, ParkingBenchmark.DEPOSIT)
                .collect(Collectors.groupingBy(Attempt::userId));
        return count(byUser.entrySet().stream().flatMap(entry -> {
            AuditAccount account = accounts.get(entry.getKey());
            boolean equal = equal(account, entry.getValue());
            return entry.getValue().stream().map(item -> {
                if (item.correlationId() != null && background.contains(backgroundKey(item))) {
                    return Level.BY_ID;
                }
                if (account == null || account.depositCount() == null || account.depositCount() == 0) {
                    return Level.MISSING;
                }
                return equal && sameAmount.get(userAndAmount(item)) == 1 ? Level.BY_REQUEST : Level.AMBIGUOUS;
            });
        }));
    }

    /** Whether the stored number and sum are exactly those of the confirmed deposits. */
    private static boolean equal(AuditAccount account, List<Attempt> deposits) {
        long sum = deposits.stream().mapToLong(item -> item.operation().amountMinor()).sum();
        return account != null
                && Objects.equals(account.depositCount(), (long) deposits.size())
                && Objects.equals(account.depositMinor(), sum);
    }

    /** The ID alone is not enough: an entry must also name the type and the user of the operation. */
    private static Set<String> backgroundWork(Evidence evidence) {
        return evidence.audit().operations().stream()
                .filter(operation -> operation.outcome() == FinalOutcome.SUCCESS)
                .map(operation -> key(operation.correlationId(), key(operation.type(), operation.userId())))
                .collect(Collectors.toSet());
    }

    private static String backgroundKey(Attempt attempt) {
        String type = attempt.operation().type().id().toUpperCase(Locale.ROOT);
        return key(attempt.correlationId(), key(type, attempt.userId()));
    }

    private static Stream<Attempt> confirmed(Evidence evidence, BenchmarkOperation type) {
        return evidence.of(type).filter(Attempt::succeeded);
    }

    private static Stream<Attempt> possible(Evidence evidence, BenchmarkOperation type) {
        return evidence.of(type).filter(item -> item.succeeded() || item.uncertain());
    }

    private static Matching count(Stream<Level> levels) {
        Map<Level, Long> counts = levels.collect(Collectors.groupingBy(level -> level, Collectors.counting()));
        return new Matching(counts.getOrDefault(Level.BY_ID, 0L), counts.getOrDefault(Level.BY_REQUEST, 0L),
                counts.getOrDefault(Level.AMBIGUOUS, 0L), counts.getOrDefault(Level.MISSING, 0L));
    }

    private static String userAndAmount(Attempt attempt) {
        return key(attempt.userId(), String.valueOf(attempt.operation().amountMinor()));
    }

    private static String key(String first, String second) {
        return first + '\n' + second;
    }
}
