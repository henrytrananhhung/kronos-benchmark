package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.model.seed.Booking;
import com.kronos.benchmark.core.model.seed.SeedPage;
import com.kronos.benchmark.core.model.seed.SeedPageRequest;
import com.kronos.benchmark.core.model.seed.SeededSpace;
import com.kronos.benchmark.core.model.seed.SeededUser;
import com.kronos.benchmark.worker.client.ManagementClient;
import com.kronos.benchmark.worker.exception.ParticipantException;
import com.kronos.benchmark.worker.model.SeededBatch;
import com.kronos.benchmark.worker.model.Workload;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Asks the application for test users page by page and checks that the benchmark can work with them. */
final class Seeder {

    private static final int PAGE_SIZE = 250;

    private final ManagementClient client;
    private final Cancellation cancellation;

    Seeder(ManagementClient client, Cancellation cancellation) {
        this.client = client;
        this.cancellation = cancellation;
    }

    SeededBatch seed(String runId, String batchId, Workload workload, long openingBalanceMinor, Instant loginUntil) {
        List<SeededUser> users = new ArrayList<>();
        SeedPage first = null;
        while (users.size() < workload.users()) {
            cancellation.check();
            int count = Math.min(PAGE_SIZE, workload.users() - users.size());
            SeedPage page = client.seed(new SeedPageRequest(runId, batchId, users.size(), count, workload.users(),
                    openingBalanceMinor, workload.spaces(), loginUntil));
            if (page.users().size() != count) {
                throw new ParticipantException("Asked for " + count + " users, but got " + page.users().size());
            }
            if (first == null) {
                first = page;
            } else if (!page.booking().equals(first.booking())) {
                throw new ParticipantException("The booking information differs between seed pages");
            }
            if (page.credentialsExpireAt().isBefore(loginUntil)) {
                throw new ParticipantException("The login data expires at " + page.credentialsExpireAt()
                        + ", but is needed until " + loginUntil);
            }
            users.addAll(page.users());
        }
        check(first, users, workload);
        return new SeededBatch(first.booking(), first.spaces(), users);
    }

    private static void check(SeedPage page, List<SeededUser> users, Workload workload) {
        Booking booking = page.booking();
        if (!booking.open()) {
            throw new ParticipantException("Booking is not open for this batch");
        }
        Set<String> spaces = new HashSet<>(page.spaces().stream().map(SeededSpace::key).toList());
        if (spaces.size() != workload.spaces() || page.spaces().size() != workload.spaces()) {
            throw new ParticipantException(
                    "Exactly " + workload.spaces() + " different spaces are needed, but the seed has " + spaces.size());
        }
        Set<String> userIds = new HashSet<>();
        Set<Map<String, String>> logins = new HashSet<>();
        for (SeededUser user : users) {
            if (!userIds.add(user.userId())) {
                throw new ParticipantException("The seed contains user " + user.userId() + " twice");
            }
            if (!logins.add(user.headers())) {
                throw new ParticipantException("User " + user.userId() + " has the same login data as another user");
            }
            if (user.initialBalanceMinor() < booking.priceMinor()) {
                throw new ParticipantException("User " + user.userId() + " cannot pay for a reservation. The price is "
                        + booking.priceMinor() + " minor units; use --opening-balance to ask for more money");
            }
        }
    }
}
