package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.seed.Booking;
import com.kronos.benchmark.core.model.seed.SeedPage;
import com.kronos.benchmark.core.model.seed.SeedPageRequest;
import com.kronos.benchmark.core.model.seed.SeededSpace;
import com.kronos.benchmark.core.model.seed.SeededUser;
import com.kronos.benchmark.core.validator.OfficialPrice;
import com.kronos.benchmark.worker.client.ManagementClient;
import com.kronos.benchmark.worker.exception.ParticipantException;
import com.kronos.benchmark.worker.model.Cancellation;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.model.SeededBatch;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** Asks the application for test users page by page and checks that the benchmark can work with them. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class Seeder {

    private static final int PAGE_SIZE = 250;
    private static final int SHOWN = 10;

    private final ManagementClient client;
    private final Cancellation cancellation;

    SeededBatch seed(RunSpec spec, Workload workload, Instant loginUntil) {
        List<SeededUser> users = new ArrayList<>();
        SeedPage first = null;
        while (users.size() < workload.users()) {
            cancellation.check();
            int count = Math.min(PAGE_SIZE, workload.users() - users.size());
            SeedPage page = client.seed(new SeedPageRequest(spec.runId(), spec.batchId(workload), users.size(), count,
                    workload.users(), spec.openingBalanceMinor(), workload.spaces(), loginUntil));
            if (page.users().size() != count) {
                throw new ParticipantException("Asked for " + count + " users, but got " + page.users().size());
            }
            if (first == null) {
                first = page;
                OfficialPrice.check(spec.preset(), page.booking().priceMinor());
                checkSpaces(page.spaces(), workload.spaces());
            } else if (!numbers(page.spaces()).equals(numbers(first.spaces()))
                    || page.spaces().size() != first.spaces().size()) {
                throw new ParticipantException("The parking spaces differ between seed pages");
            } else if (!page.booking().equals(first.booking())) {
                throw new ParticipantException("The booking information differs between seed pages");
            }
            // Without a login nothing expires: the mapper has already refused a missing time when users log in.
            if (page.credentialsExpireAt() != null && page.credentialsExpireAt().isBefore(loginUntil)) {
                throw new ParticipantException("The login data expires at " + page.credentialsExpireAt()
                        + ", but is needed until " + loginUntil);
            }
            users.addAll(page.users());
        }
        check(first.booking(), users);
        return new SeededBatch(first.booking(), first.spaces(), users);
    }

    /** IDs may be any text or number. The logical numbers must be 1, 2, 3 and so on, each exactly once. */
    private static void checkSpaces(List<SeededSpace> spaces, int needed) {
        int different = numbers(spaces).size();
        if (spaces.size() != needed || different != needed) {
            throw new ParticipantException("Exactly " + needed + " spaces with different IDs are needed, but the seed has "
                    + spaces.size() + " spaces with " + different + " different IDs");
        }
        Set<Integer> missing = new TreeSet<>(IntStream.rangeClosed(1, needed).boxed().toList());
        Set<Integer> wrong = new TreeSet<>();
        for (SeededSpace space : spaces) {
            if (!missing.remove(space.number())) {
                wrong.add(space.number());
            }
        }
        if (!wrong.isEmpty()) {
            throw new ParticipantException("The space numbers must be 1 to " + needed
                    + ", each exactly once. Repeated or not allowed: " + first(wrong) + ". Missing: " + first(missing));
        }
    }

    private static Map<String, Integer> numbers(List<SeededSpace> spaces) {
        return spaces.stream().collect(Collectors.toMap(SeededSpace::key, SeededSpace::number, (a, b) -> a));
    }

    private static String first(Set<Integer> numbers) {
        String shown = numbers.stream().limit(SHOWN).map(String::valueOf).collect(Collectors.joining(", "));
        return numbers.size() > SHOWN ? shown + " and " + (numbers.size() - SHOWN) + " more" : shown;
    }

    private static void check(Booking booking, List<SeededUser> users) {
        if (!booking.open()) {
            throw new ParticipantException("Booking is not open for this batch");
        }
        Set<String> userIds = new HashSet<>();
        Set<Map<String, String>> logins = new HashSet<>();
        for (SeededUser user : users) {
            if (!userIds.add(user.userId())) {
                throw new ParticipantException("The seed contains user " + user.userId() + " twice");
            }
            if (!user.headers().isEmpty() && !logins.add(user.headers())) {
                throw new ParticipantException("User " + user.userId() + " has the same login data as another user");
            }
            if (user.initialBalanceMinor() < booking.priceMinor()) {
                throw new ParticipantException("User " + user.userId() + " cannot pay for a reservation. The price is "
                        + booking.priceMinor() + " minor units; use --opening-balance to ask for more money");
            }
        }
    }
}
