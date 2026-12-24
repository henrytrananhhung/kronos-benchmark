package com.kronos.benchmark.mock.parking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.mock.common.exception.ApiException;
import com.kronos.benchmark.mock.common.service.IdGenerator;
import com.kronos.benchmark.mock.parking.config.ParkingProperties;
import com.kronos.benchmark.mock.parking.model.Account;
import com.kronos.benchmark.mock.parking.model.Fault;
import com.kronos.benchmark.mock.parking.model.Processing;
import com.kronos.benchmark.mock.parking.model.SeedOrder;
import com.kronos.benchmark.mock.parking.repository.ParkingRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Booking rules, including the race for which the whole benchmark exists. */
class BookingTest {

    private static final String BATCH = "batch-1";
    private final ParkingRepository repository = new ParkingRepository();
    private final IdGenerator ids = new IdGenerator();

    /** The services of the application, put together by hand with a chosen time and chosen faults. */
    private final class Application {
        private final SeedService seed;
        private final ReservationService reservations;
        private final WalletService wallet;
        private final AuditService audit = new AuditService(repository);
        private final CleanupService cleanup = new CleanupService(repository);

        private Application(Instant now, Fault... enabled) {
            ParkingProperties properties = new ParkingProperties(80, 1000, "USD", LocalTime.of(20, 0), ZoneId.of("UTC"), "",
                    Processing.SYNCHRONOUS, Duration.ZERO, 0, Set.of(enabled));
            BookingCalendar calendar = new BookingCalendar(properties, Clock.fixed(now, ZoneOffset.UTC));
            FaultInjector faults = new FaultInjector(properties);
            this.seed = new SeedService(repository, calendar, ids, properties);
            this.reservations = new ReservationService(repository, calendar, ids, faults, properties);
            this.wallet = new WalletService(repository, ids, faults);
        }

        private List<Account> seed(int users) {
            return seed.seed(new SeedOrder(BATCH, 0, users, users, 10_000, "USD", 80,
                    Instant.parse("2026-12-16T11:00:00Z"))).accounts();
        }
    }

    private final Instant morning = Instant.parse("2026-12-16T10:00:00Z");

    @Test
    @DisplayName("1,000 users race for 80 spaces: exactly 80 reservations and 80 charges")
    void race() throws Exception {
        Application application = new Application(morning);
        List<Account> users = application.seed(1000);
        CountDownLatch ready = new CountDownLatch(users.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> answers = new ArrayList<>();

        try (ExecutorService threads = Executors.newFixedThreadPool(users.size())) {
            for (int i = 0; i < users.size(); i++) {
                Account user = users.get(i);
                int space = i % 80 + 1;
                answers.add(threads.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        application.reservations.reserve(user, user.vehicleId(), space);
                        return "RESERVED";
                    } catch (ApiException e) {
                        return e.code();
                    }
                }));
            }
            ready.await();
            start.countDown();
        }

        List<String> results = new ArrayList<>();
        for (Future<String> answer : answers) {
            results.add(answer.get());
        }
        assertThat(results.stream().collect(Collectors.groupingBy(result -> result, Collectors.counting())))
                .isEqualTo(Map.of("RESERVED", 80L, "SPACE_ALREADY_RESERVED", 920L));
        AuditService.Summary summary = application.audit.summary(BATCH);
        assertThat(summary.reservations()).isEqualTo(80);
        assertThat(summary.charges()).isEqualTo(80);
        assertThat(application.audit.reservations(BATCH)).extracting(item -> item.spaceId()).doesNotHaveDuplicates();
        assertThat(application.audit.accounts(BATCH)).allSatisfy(facts ->
                assertThat(facts.closingMinor()).isEqualTo(10_000 - facts.chargedMinor()));
    }

    @Test
    @DisplayName("ordinary users wait until 20:00, a benchmark batch does not")
    void openingTime() {
        Account ordinary = new Account(1, 2, "ordinary", null, 10_000);
        repository.inTransaction(() -> {
            repository.addAccount(ordinary);
            return null;
        });

        Application before = new Application(Instant.parse("2026-12-16T19:59:59Z"));
        assertThatThrownBy(() -> before.reservations.reserve(ordinary, 2, 1))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo("BOOKING_CLOSED"));
        Application after = new Application(Instant.parse("2026-12-16T20:00:00Z"));
        assertThat(after.reservations.reserve(ordinary, 2, 1).spaceId()).isEqualTo(1);
    }

    @Test
    @DisplayName("a user without money is refused")
    void insufficientBalance() {
        Application application = new Application(morning);
        Account poor = application.seed.seed(new SeedOrder(
                BATCH, 0, 1, 1, 999, "USD", 80, morning.plusSeconds(60))).accounts().getFirst();

        assertCode("INSUFFICIENT_BALANCE", () -> application.reservations.reserve(poor, poor.vehicleId(), 1));
        assertThat(application.audit.summary(BATCH).reservations()).isZero();
    }

    @Test
    @DisplayName("work that arrives after the cleanup changes nothing")
    void lateWork() {
        Application application = new Application(morning);
        Account user = application.seed(1).getFirst();
        application.cleanup.cleanUp(BATCH);

        assertCode("BATCH_CLOSED", () -> application.reservations.reserve(user, user.vehicleId(), 1));
        assertCode("BATCH_CLOSED", () -> application.wallet.deposit(user, "key", 100));
        assertThat(repository.inTransaction(() -> repository.reservations().size())).isZero();
    }

    @Test
    @DisplayName("a seed page that arrives after the cleanup does not create users")
    void lateSeed() {
        Application application = new Application(morning);
        application.cleanup.cleanUp(BATCH);

        assertCode("BATCH_CLOSED", () -> application.seed(1));
    }

    @Test
    @DisplayName("every deliberate mistake really happens when it is enabled")
    void faults() {
        Application application =
                new Application(morning, Fault.DOUBLE_BOOKING, Fault.DOUBLE_CHARGE, Fault.LOST_DEPOSIT);
        List<Account> users = application.seed(2);

        application.reservations.reserve(users.get(0), users.get(0).vehicleId(), 1);
        application.reservations.reserve(users.get(1), users.get(1).vehicleId(), 1);
        application.wallet.deposit(users.get(0), "key", 500);

        assertThat(application.audit.reservations(BATCH)).extracting(item -> item.spaceId()).containsExactly(1, 1);
        assertThat(application.audit.accounts(BATCH)).extracting(facts -> facts.chargedMinor())
                .containsExactly(2000L, 1000L);
        assertThat(application.audit.accounts(BATCH)).extracting(facts -> facts.depositCount()).containsOnly(0);
    }

    private static void assertCode(String code, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(code));
    }
}
