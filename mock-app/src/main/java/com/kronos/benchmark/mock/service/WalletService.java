package com.kronos.benchmark.mock.service;

import com.kronos.benchmark.mock.exception.ApiException;
import com.kronos.benchmark.mock.model.Account;
import com.kronos.benchmark.mock.model.Deposit;
import com.kronos.benchmark.mock.model.Fault;
import com.kronos.benchmark.mock.repository.ParkingRepository;
import org.springframework.stereotype.Service;

@Service
public class WalletService {

    private final ParkingRepository repository;
    private final IdGenerator ids;
    private final FaultInjector faults;

    public WalletService(ParkingRepository repository, IdGenerator ids, FaultInjector faults) {
        this.repository = repository;
        this.ids = ids;
        this.faults = faults;
    }

    public record Receipt(Deposit deposit, long balanceMinor) {
    }

    public long balance(Account account) {
        return repository.inTransaction(account::balanceMinor);
    }

    /** Adds money. The same idempotency key of the same user is counted once. */
    public Receipt deposit(Account account, String idempotencyKey, long amountMinor) {
        return repository.inTransaction(() -> {
            if (!repository.isActive(account)) {
                throw ApiException.conflict("BATCH_CLOSED", "This test data was already removed");
            }
            Deposit earlier = account.deposits().get(idempotencyKey);
            if (earlier != null) {
                if (earlier.amountMinor() != amountMinor) {
                    throw ApiException.conflict("IDEMPOTENCY_KEY_REUSED", "The key was used for another amount");
                }
                return new Receipt(earlier, account.balanceMinor());
            }
            Deposit deposit = new Deposit("d-" + ids.next(), amountMinor);
            if (!faults.strikes(Fault.LOST_DEPOSIT)) {
                account.deposit(idempotencyKey, deposit);
            }
            return new Receipt(deposit, account.balanceMinor());
        });
    }
}
