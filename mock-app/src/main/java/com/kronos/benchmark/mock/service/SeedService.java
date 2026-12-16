package com.kronos.benchmark.mock.service;

import com.kronos.benchmark.mock.config.MockProperties;
import com.kronos.benchmark.mock.exception.ApiException;
import com.kronos.benchmark.mock.model.Account;
import com.kronos.benchmark.mock.model.Batch;
import com.kronos.benchmark.mock.model.BookingWindow;
import com.kronos.benchmark.mock.repository.ParkingRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

/** Creates the users of a benchmark batch page by page. Repeating a page returns the same users. */
@Service
public class SeedService {

    private static final Duration LONGEST_LOGIN = Duration.ofHours(24);
    private static final int LARGEST_PAGE = 1000;

    private final ParkingRepository repository;
    private final BookingCalendar calendar;
    private final IdGenerator ids;
    private final MockProperties properties;

    public SeedService(ParkingRepository repository, BookingCalendar calendar, IdGenerator ids,
            MockProperties properties) {
        this.repository = repository;
        this.calendar = calendar;
        this.ids = ids;
        this.properties = properties;
    }

    /** What both seed formats ask for. */
    public record Request(String batchId, int offset, int count, int totalUsers, long openingMinor, String currency,
            int requiredSpaces, Instant credentialsValidUntil) {
    }

    public record Page(Batch batch, List<Account> accounts) {
    }

    public Page seed(Request request) {
        check(request);
        return repository.inTransaction(() -> {
            Batch batch = findOrCreate(request);
            for (int i = request.offset(); i < request.offset() + request.count(); i++) {
                if (!batch.accounts().containsKey(i)) {
                    Account account =
                            new Account(ids.next(), ids.next(), ids.token(), batch, request.openingMinor());
                    batch.accounts().put(i, account);
                    repository.addAccount(account);
                }
            }
            return new Page(batch, List.copyOf(
                    batch.accounts().subMap(request.offset(), request.offset() + request.count()).values()));
        });
    }

    private void check(Request request) {
        if (request.offset() < 0 || request.count() < 1 || request.count() > LARGEST_PAGE
                || (long) request.offset() + request.count() > request.totalUsers()) {
            throw ApiException.badRequest("The page does not fit the number of users");
        }
        if (request.openingMinor() < 0) {
            throw ApiException.badRequest("The opening balance is negative");
        }
        if (!request.currency().equals(properties.currency())) {
            throw ApiException.badRequest("The only currency is " + properties.currency());
        }
        if (request.requiredSpaces() > properties.spaces()) {
            throw ApiException.badRequest("There are only " + properties.spaces() + " spaces");
        }
        if (request.credentialsValidUntil().isAfter(calendar.now().plus(LONGEST_LOGIN))) {
            throw ApiException.badRequest("Logins last 24 hours at most");
        }
    }

    private Batch findOrCreate(Request request) {
        if (repository.isClosed(request.batchId())) {
            throw ApiException.conflict("BATCH_CLOSED", "This batch was already cleaned");
        }
        Batch existing = repository.findBatch(request.batchId());
        if (existing != null) {
            if (existing.totalUsers() != request.totalUsers() || existing.openingMinor() != request.openingMinor()) {
                throw ApiException.conflict("BATCH_MISMATCH", "This batch was started with other values");
            }
            return existing;
        }
        BookingWindow window = calendar.openNow();
        if (repository.reservations().stream().anyMatch(item -> item.date().equals(window.date()))) {
            throw ApiException.conflict("SPACES_NOT_FREE", "Other reservations exist on " + window.date());
        }
        Batch batch = new Batch(request.batchId(), request.totalUsers(), request.openingMinor(), window,
                request.credentialsValidUntil().plus(Duration.ofMinutes(5)));
        repository.addBatch(batch);
        return batch;
    }
}
