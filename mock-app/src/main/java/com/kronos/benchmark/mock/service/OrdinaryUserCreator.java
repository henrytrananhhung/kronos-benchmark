package com.kronos.benchmark.mock.service;

import com.kronos.benchmark.mock.config.MockProperties;
import com.kronos.benchmark.mock.model.Account;
import com.kronos.benchmark.mock.repository.ParkingRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Creates one user outside every benchmark batch, when a token is configured. */
@Component
class OrdinaryUserCreator implements ApplicationRunner {

    private static final long OPENING_MINOR = 10_000;

    private final MockProperties properties;
    private final ParkingRepository repository;
    private final IdGenerator ids;

    OrdinaryUserCreator(MockProperties properties, ParkingRepository repository, IdGenerator ids) {
        this.properties = properties;
        this.repository = repository;
        this.ids = ids;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        String token = properties.ordinaryUserToken();
        if (token == null || token.isBlank()) {
            return;
        }
        repository.inTransaction(() -> {
            Account account = new Account(ids.next(), ids.next(), token, null, OPENING_MINOR);
            repository.addAccount(account);
            return account;
        });
    }
}
