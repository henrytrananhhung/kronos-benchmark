package com.kronos.benchmark.mock.service;

import com.kronos.benchmark.mock.config.MockProperties;
import com.kronos.benchmark.mock.exception.ApiException;
import com.kronos.benchmark.mock.model.Account;
import com.kronos.benchmark.mock.model.Batch;
import com.kronos.benchmark.mock.model.Fault;
import com.kronos.benchmark.mock.model.Job;
import com.kronos.benchmark.mock.model.Processing;
import com.kronos.benchmark.mock.repository.ParkingRepository;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Decides accepted requests one after the other, in the order in which they arrived. It stands in for a message queue
 * with one consumer, and calls the same services as the direct answers do.
 */
@Service
public class BackgroundProcessor {

    private static final Logger LOG = LoggerFactory.getLogger(BackgroundProcessor.class);
    private static final Map<String, String> REASONS = Map.of(
            "SPACE_ALREADY_RESERVED", "SPACE_TAKEN",
            "VEHICLE_ALREADY_RESERVED", "ALREADY_HAS_SPACE",
            "INSUFFICIENT_BALANCE", "INSUFFICIENT_BALANCE",
            "BOOKING_CLOSED", "BOOKING_CLOSED");

    private final ReservationService reservations;
    private final WalletService wallet;
    private final ParkingRepository repository;
    private final IdGenerator ids;
    private final FaultInjector faults;
    private final MockProperties properties;
    private final Clock clock;
    private final LinkedBlockingQueue<Job> queue = new LinkedBlockingQueue<>();
    private Thread worker;

    public BackgroundProcessor(ReservationService reservations, WalletService wallet, ParkingRepository repository,
            IdGenerator ids, FaultInjector faults, MockProperties properties, Clock clock) {
        this.reservations = reservations;
        this.wallet = wallet;
        this.repository = repository;
        this.ids = ids;
        this.faults = faults;
        this.properties = properties;
        this.clock = clock;
    }

    @PostConstruct
    void start() {
        if (properties.processing() != Processing.SYNCHRONOUS && !faults.isEnabled(Fault.WORK_NEVER_ENDS)) {
            worker = Thread.ofPlatform().name("background").daemon().start(this::work);
        }
    }

    @PreDestroy
    void stop() {
        if (worker != null) {
            worker.interrupt();
        }
    }

    /** Whether this account's reservations are decided later. Ordinary users always get a final answer. */
    public boolean takesReservations(Account account) {
        return account.batch() != null && properties.processing() != Processing.SYNCHRONOUS;
    }

    public boolean takesDeposits(Account account) {
        return account.batch() != null && properties.processing() == Processing.ASYNCHRONOUS;
    }

    /** Accepts a reservation and returns its request ID. */
    public String reserve(Account account, long vehicleId, int spaceId) {
        if (properties.processing() == Processing.HYBRID) {
            reservations.requirePossible(account, vehicleId, spaceId);
        } else {
            reservations.requireValid(account, vehicleId, spaceId);
        }
        return accept(Job.Type.RESERVE, "q-" + ids.next(), account, spaceId, null);
    }

    /** Accepts a deposit. Its request ID is the idempotency key that the caller chose. */
    public String deposit(Account account, String requestId, long amountMinor) {
        return accept(Job.Type.DEPOSIT, requestId, account, null, amountMinor);
    }

    private String accept(Job.Type type, String requestId, Account account, Integer spaceId, Long amountMinor) {
        account.batch().jobAccepted();
        queue.add(new Job(type, requestId, account, spaceId, amountMinor,
                clock.instant().plus(properties.processingDelay())));
        return requestId;
    }

    private void work() {
        long pause = properties.processingPerSecond() == 0 ? 0 : 1_000_000_000L / properties.processingPerSecond();
        long next = System.nanoTime();
        try {
            while (true) {
                Job job = queue.take();
                long wait = Duration.between(clock.instant(), job.dueAt()).toMillis();
                if (wait > 0) {
                    Thread.sleep(wait);
                }
                // A fixed speed for showing a growing backlog. Time without work is not saved up.
                next = Math.max(next + pause, System.nanoTime() - pause);
                long early = next - System.nanoTime();
                if (early > 0) {
                    Thread.sleep(early / 1_000_000, (int) (early % 1_000_000));
                }
                finish(job);
            }
        } catch (InterruptedException e) {
            LOG.info("Background processing ends");
        }
    }

    private void finish(Job job) {
        Batch batch = job.account().batch();
        repository.inTransaction(() -> {
            // A cleaned batch is fenced: its late jobs change nothing.
            if (repository.isActive(job.account())) {
                batch.jobFinished(decide(job));
            }
            return null;
        });
    }

    private Job.Finished decide(Job job) {
        try {
            String reservationId = null;
            if (job.type() == Job.Type.RESERVE) {
                reservationId = reservations.reserve(job.account(), job.account().vehicleId(), job.spaceId())
                        .reservationId();
            } else {
                wallet.deposit(job.account(), job.requestId(), job.amount());
            }
            return new Job.Finished(job, true, null, reservationId, clock.instant());
        } catch (ApiException e) {
            return new Job.Finished(job, false, REASONS.getOrDefault(e.code(), "OTHER"), null, clock.instant());
        }
    }
}
