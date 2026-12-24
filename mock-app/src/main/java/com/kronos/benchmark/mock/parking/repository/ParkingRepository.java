package com.kronos.benchmark.mock.parking.repository;

import com.kronos.benchmark.mock.parking.model.Account;
import com.kronos.benchmark.mock.parking.model.Batch;
import com.kronos.benchmark.mock.parking.model.Reservation;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.springframework.stereotype.Repository;

/**
 * All data of the mock, in memory. One lock stands in for database transactions: everything that happens inside
 * {@link #inTransaction} is visible completely or not at all.
 */
@Repository
public class ParkingRepository {

    private final ReentrantLock lock = new ReentrantLock();
    private final Map<String, Account> accountsByToken = new ConcurrentHashMap<>();
    private final Map<String, Account> accountsById = new ConcurrentHashMap<>();
    private final Map<String, Batch> batches = new HashMap<>();
    private final Set<String> closedBatches = new HashSet<>();
    private final Map<String, Reservation> reservations = new LinkedHashMap<>();
    private final Map<DayKey, Reservation> bySpace = new HashMap<>();
    private final Map<DayKey, Reservation> byVehicle = new HashMap<>();

    private record DayKey(LocalDate date, long id) {
    }

    public <T> T inTransaction(Supplier<T> work) {
        lock.lock();
        try {
            return work.get();
        } finally {
            lock.unlock();
        }
    }

    /** Can be called outside a transaction. */
    public Account findByToken(String token) {
        return accountsByToken.get(token);
    }

    /** Can be called outside a transaction. For the business APIs without a login. */
    public Account findByUserId(String userId) {
        return userId == null ? null : accountsById.get(userId);
    }

    /** Only for deliberate mistakes: the first user of a batch, or null without one. */
    public Account anyAccount() {
        return inTransaction(() -> batches.values().stream()
                .flatMap(batch -> batch.accounts().values().stream()).findFirst().orElse(null));
    }

    public void addAccount(Account account) {
        requireTransaction();
        accountsByToken.put(account.token(), account);
        accountsById.put(String.valueOf(account.userId()), account);
    }

    public Batch findBatch(String batchId) {
        requireTransaction();
        return batches.get(batchId);
    }

    public void addBatch(Batch batch) {
        requireTransaction();
        batches.put(batch.id(), batch);
    }

    public boolean isClosed(String batchId) {
        requireTransaction();
        return closedBatches.contains(batchId);
    }

    /** Whether the user may still change data. False for a batch that was cleaned while a request was running. */
    public boolean isActive(Account account) {
        requireTransaction();
        return account.batch() == null || batches.get(account.batch().id()) == account.batch();
    }

    public Reservation findBySpace(LocalDate date, int spaceId) {
        requireTransaction();
        return bySpace.get(new DayKey(date, spaceId));
    }

    public Reservation findByVehicle(LocalDate date, long vehicleId) {
        requireTransaction();
        return byVehicle.get(new DayKey(date, vehicleId));
    }

    public void addReservation(Reservation reservation) {
        requireTransaction();
        reservations.put(reservation.reservationId(), reservation);
        bySpace.put(new DayKey(reservation.date(), reservation.spaceId()), reservation);
        byVehicle.put(new DayKey(reservation.date(), reservation.account().vehicleId()), reservation);
    }

    public Collection<Reservation> reservations() {
        requireTransaction();
        return reservations.values();
    }

    /** Removes a batch with everything that belongs to it, and refuses it from now on, even when it never existed. */
    public int closeBatch(String batchId) {
        requireTransaction();
        closedBatches.add(batchId);
        Batch batch = batches.remove(batchId);
        if (batch == null) {
            return 0;
        }
        List<Reservation> old = reservations.values().stream().filter(item -> item.belongsTo(batch)).toList();
        for (Reservation reservation : old) {
            reservations.remove(reservation.reservationId());
            bySpace.remove(new DayKey(reservation.date(), reservation.spaceId()), reservation);
            byVehicle.remove(new DayKey(reservation.date(), reservation.account().vehicleId()), reservation);
        }
        batch.accounts().values().forEach(account -> {
            accountsByToken.remove(account.token());
            accountsById.remove(String.valueOf(account.userId()));
        });
        return old.size();
    }

    private void requireTransaction() {
        if (!lock.isHeldByCurrentThread()) {
            throw new IllegalStateException("This needs a transaction");
        }
    }
}
