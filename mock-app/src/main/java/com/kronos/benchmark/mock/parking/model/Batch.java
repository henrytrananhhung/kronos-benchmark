package com.kronos.benchmark.mock.parking.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** The test data of one benchmark run. Everything except the counters is guarded by the repository's lock. */
@RequiredArgsConstructor
@Getter
public final class Batch {

    private final String id;
    private final int totalUsers;
    private final long openingMinor;
    private final BookingWindow window;
    private final Instant credentialsExpireAt;
    /** Users by their position in the batch. */
    private final SortedMap<Integer, Account> accounts = new TreeMap<>();
    @Getter(AccessLevel.NONE)
    private final AtomicInteger runningRequests = new AtomicInteger();
    @Getter(AccessLevel.NONE)
    private final AtomicInteger waitingJobs = new AtomicInteger();
    /** Outcomes of accepted requests, in the order in which they were decided. */
    private final List<Job.Finished> finishedJobs = new ArrayList<>();

    public void requestStarted() {
        runningRequests.incrementAndGet();
    }

    public void requestEnded() {
        runningRequests.decrementAndGet();
    }

    public void jobAccepted() {
        waitingJobs.incrementAndGet();
    }

    /** Call this in the transaction that stored the outcome, so the audit never sees one without the other. */
    public void jobFinished(Job.Finished finished) {
        finishedJobs.add(finished);
        waitingJobs.decrementAndGet();
    }

    /** Requests that are still running, and accepted ones that are not decided yet. */
    public int outstanding() {
        return runningRequests.get() + waitingJobs.get();
    }
}
