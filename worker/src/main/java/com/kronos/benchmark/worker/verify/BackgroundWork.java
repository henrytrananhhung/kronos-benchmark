package com.kronos.benchmark.worker.verify;

import com.kronos.benchmark.core.model.evidence.AuditOperation;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Connects requests that were accepted for later with what the audit says about them. An entry counts only when it
 * clearly belongs to the request. Otherwise the request keeps its open outcome, because nothing about it is proven.
 */
final class BackgroundWork {

    enum Match {
        /** One entry, and it describes the request that was sent. */
        CONFIRMED,
        /** The audit does not mention the request, or the answer had no ID. */
        MISSING,
        /** Several requests or different entries share the ID, so nobody can say which is right. */
        AMBIGUOUS,
        /** The only entry with this ID describes another operation than the one that was sent. */
        WRONG
    }

    /** A request that was answered with "accepted". The ID may be missing. */
    record Request(BenchmarkOperation type, String id, String userId, String spaceId, long amountMinor) {

        static Request of(Attempt attempt) {
            return new Request(attempt.operation().type(), attempt.correlationId(), attempt.userId(),
                    attempt.spaceId(), attempt.operation().amountMinor());
        }

        private Key key() {
            return new Key(typeName(), id);
        }

        /** The audit contract names the operations in capitals. */
        private String typeName() {
            return type.id().toUpperCase(Locale.ROOT);
        }
    }

    /**
     * @param entry  only for CONFIRMED
     * @param detail what does not fit, or null
     */
    record Found(Match match, AuditOperation entry, String detail) {
    }

    /** An application may number its reservations and its deposits separately. */
    private record Key(String type, String id) {
    }

    private final Map<String, Set<AuditOperation>> entries;
    private final Map<Key, Long> requests;

    /** @param accepted every request that was accepted for later */
    BackgroundWork(List<AuditOperation> operations, Collection<Request> accepted) {
        // The same entry twice is the same statement. Only different ones contradict each other.
        this.entries = operations.stream().collect(
                Collectors.groupingBy(AuditOperation::correlationId, Collectors.toCollection(LinkedHashSet::new)));
        this.requests = accepted.stream().filter(request -> request.id() != null)
                .collect(Collectors.groupingBy(Request::key, Collectors.counting()));
    }

    Found find(Request request) {
        if (request.id() == null) {
            return new Found(Match.MISSING, null, "the answer had no ID");
        }
        long sharing = requests.getOrDefault(request.key(), 0L);
        if (sharing > 1) {
            return new Found(Match.AMBIGUOUS, null, sharing + " requests have the ID " + request.id());
        }
        // An entry that belongs to a request of another type with the same number says nothing about this one.
        List<AuditOperation> found = entries.getOrDefault(request.id(), Set.of()).stream()
                .filter(entry -> entry.type().equals(request.typeName()) || !requests.containsKey(key(entry)))
                .toList();
        if (found.isEmpty()) {
            return new Found(Match.MISSING, null, "the audit does not mention the ID " + request.id());
        }
        if (found.size() > 1) {
            return new Found(Match.AMBIGUOUS, null,
                    "the audit has " + found.size() + " different entries for the ID " + request.id());
        }
        AuditOperation entry = found.getFirst();
        String difference = difference(request, entry);
        return difference == null ? new Found(Match.CONFIRMED, entry, null) : new Found(Match.WRONG, null,
                "the audit names " + difference + " for the ID " + request.id());
    }

    private static String difference(Request request, AuditOperation entry) {
        if (!entry.type().equals(request.typeName())) {
            return entry.type();
        }
        if (!entry.userId().equals(request.userId())) {
            return "user " + entry.userId();
        }
        // Optional fields prove nothing when they are missing.
        if (entry.spaceId() != null && request.spaceId() != null && !entry.spaceId().equals(request.spaceId())) {
            return "space " + entry.spaceId();
        }
        if (request.type().equals(ParkingBenchmark.DEPOSIT) && entry.amountMinor() != null
                && entry.amountMinor() != request.amountMinor()) {
            return "the amount " + entry.amountMinor();
        }
        return null;
    }

    /**
     * Entries that belong to no accepted request. They are not wrong, because the answer of a request may have been
     * lost, and an application may also list what it answered at once. They never confirm an outcome.
     */
    long unrelated() {
        Set<String> ids = new HashSet<>(requests.keySet().stream().map(Key::id).toList());
        return entries.entrySet().stream().filter(entry -> !ids.contains(entry.getKey()))
                .mapToLong(entry -> entry.getValue().size()).sum();
    }

    private static Key key(AuditOperation entry) {
        return new Key(entry.type(), entry.correlationId());
    }
}
