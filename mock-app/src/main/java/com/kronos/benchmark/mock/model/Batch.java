package com.kronos.benchmark.mock.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

/** The test data of one benchmark run. Everything except the counters is guarded by the repository's lock. */
public final class Batch {

    private final String id;
    private final int totalUsers;
    private final long openingMinor;
    private final BookingWindow window;
    private final Instant credentialsExpireAt;
    private final SortedMap<Integer, Account> accounts = new TreeMap<>();
    private final AtomicInteger runningRequests = new AtomicInteger();
    private final AtomicInteger waitingJobs = new AtomicInteger();
    private final List<Job.Finished> finishedJobs = new ArrayList<>();

    public Batch(String id, int totalUsers, long openingMinor, BookingWindow window, Instant credentialsExpireAt) {
        this.id = id;
        this.totalUsers = totalUsers;
        this.openingMinor = openingMinor;
        this.window = window;
        this.credentialsExpireAt = credentialsExpireAt;
    }

    public String id() {
        return id;
    }

    public int totalUsers() {
        return totalUsers;
    }

    public long openingMinor() {
        return openingMinor;
    }

    public BookingWindow window() {
        return window;
    }

    public Instant credentialsExpireAt() {
        return credentialsExpireAt;
    }

    /** Users by their position in the batch. */
    public SortedMap<Integer, Account> accounts() {
        return accounts;
    }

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

    /** Outcomes of accepted requests, in the order in which they were decided. */
    public List<Job.Finished> finishedJobs() {
        return finishedJobs;
    }
}
