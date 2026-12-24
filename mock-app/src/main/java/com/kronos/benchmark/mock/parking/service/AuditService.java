package com.kronos.benchmark.mock.parking.service;

import com.kronos.benchmark.mock.parking.model.Account;
import com.kronos.benchmark.mock.parking.model.Batch;
import com.kronos.benchmark.mock.parking.model.Charge;
import com.kronos.benchmark.mock.parking.model.Deposit;
import com.kronos.benchmark.mock.parking.model.Job;
import com.kronos.benchmark.mock.parking.model.Reservation;
import com.kronos.benchmark.mock.parking.repository.ParkingRepository;
import java.util.List;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Reads the stored facts of a batch. An unknown batch has no facts. */
@Service
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class AuditService {

    private final ParkingRepository repository;

    /** @param batch null when the batch is unknown */
    public record Summary(Batch batch, int outstanding, int reservations, int charges, int accounts,
            int operations, int otherReservations) {
    }

    public record AccountFacts(Account account, int depositCount, long depositMinor, long chargedMinor,
            long closingMinor) {
    }

    public record ChargeFacts(Account account, Charge charge) {
    }

    public Summary summary(String batchId) {
        return read(batchId, new Summary(null, 0, 0, 0, 0, 0, 0), batch -> {
            int own = 0;
            int others = 0;
            for (Reservation reservation : repository.reservations()) {
                if (reservation.belongsTo(batch)) {
                    own++;
                } else if (reservation.date().equals(batch.window().date())) {
                    others++;
                }
            }
            int charges = batch.accounts().values().stream().mapToInt(account -> account.charges().size()).sum();
            return new Summary(batch, batch.outstanding(), own, charges, batch.accounts().size(),
                    batch.finishedJobs().size(), others);
        });
    }

    public List<Reservation> reservations(String batchId) {
        return read(batchId, List.of(),
                batch -> repository.reservations().stream().filter(item -> item.belongsTo(batch)).toList());
    }

    public List<ChargeFacts> charges(String batchId) {
        return read(batchId, List.of(), batch -> batch.accounts().values().stream()
                .flatMap(account -> account.charges().stream().map(charge -> new ChargeFacts(account, charge)))
                .toList());
    }

    public List<AccountFacts> accounts(String batchId) {
        return read(batchId, List.of(), batch -> batch.accounts().values().stream()
                .map(account -> new AccountFacts(
                        account,
                        account.deposits().size(),
                        account.deposits().values().stream().mapToLong(Deposit::amountMinor).sum(),
                        account.charges().stream().mapToLong(Charge::amountMinor).sum(),
                        account.balanceMinor()))
                .toList());
    }

    /** Outcomes of accepted requests. */
    public List<Job.Finished> finishedJobs(String batchId) {
        return read(batchId, List.of(), batch -> List.copyOf(batch.finishedJobs()));
    }

    private <T> T read(String batchId, T nothing, Function<Batch, T> reader) {
        return repository.inTransaction(() -> {
            Batch batch = repository.findBatch(batchId);
            return batch == null ? nothing : reader.apply(batch);
        });
    }
}
