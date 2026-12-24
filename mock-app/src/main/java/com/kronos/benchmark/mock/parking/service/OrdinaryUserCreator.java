package com.kronos.benchmark.mock.parking.service;

import com.kronos.benchmark.mock.common.service.IdGenerator;
import com.kronos.benchmark.mock.parking.config.ParkingProperties;
import com.kronos.benchmark.mock.parking.model.Account;
import com.kronos.benchmark.mock.parking.repository.ParkingRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Creates one user outside every benchmark batch, when a token is configured. */
@Component
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class OrdinaryUserCreator implements ApplicationRunner {

    private static final long OPENING_MINOR = 10_000;

    private final ParkingProperties properties;
    private final ParkingRepository repository;
    private final IdGenerator ids;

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
