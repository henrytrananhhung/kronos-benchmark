package com.kronos.benchmark.mock.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One user with vehicle, login token and wallet. The wallet is guarded by the repository's lock. */
public final class Account {

    private final long userId;
    private final long vehicleId;
    private final String token;
    private final Batch batch;
    private final long openingMinor;
    private final List<Charge> charges = new ArrayList<>();
    private final Map<String, Deposit> deposits = new LinkedHashMap<>();
    private long balanceMinor;

    /** @param batch the benchmark batch, or null for an ordinary user */
    public Account(long userId, long vehicleId, String token, Batch batch, long openingMinor) {
        this.userId = userId;
        this.vehicleId = vehicleId;
        this.token = token;
        this.batch = batch;
        this.openingMinor = openingMinor;
        this.balanceMinor = openingMinor;
    }

    public long userId() {
        return userId;
    }

    public long vehicleId() {
        return vehicleId;
    }

    public String token() {
        return token;
    }

    public Batch batch() {
        return batch;
    }

    public long openingMinor() {
        return openingMinor;
    }

    public long balanceMinor() {
        return balanceMinor;
    }

    public List<Charge> charges() {
        return charges;
    }

    /** Deposits by idempotency key. */
    public Map<String, Deposit> deposits() {
        return deposits;
    }

    public void charge(Charge charge) {
        charges.add(charge);
        balanceMinor -= charge.amountMinor();
    }

    public void deposit(String key, Deposit deposit) {
        deposits.put(key, deposit);
        balanceMinor += deposit.amountMinor();
    }

    /** Leaves out the token. */
    @Override
    public String toString() {
        return "Account[userId=" + userId + "]";
    }
}
