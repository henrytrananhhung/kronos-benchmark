package com.kronos.benchmark.mock.mapper;

import com.kronos.benchmark.mock.config.MockProperties;
import com.kronos.benchmark.mock.dto.CustomSeedRequest;
import com.kronos.benchmark.mock.dto.CustomSeedResponse;
import com.kronos.benchmark.mock.dto.SeedRequest;
import com.kronos.benchmark.mock.dto.SeedResponse;
import com.kronos.benchmark.mock.model.Batch;
import com.kronos.benchmark.mock.service.SeedService;
import java.util.Map;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;

/** Translates both seed formats to the same service call. */
@Component
public class SeedMapper {

    private final MockProperties properties;

    public SeedMapper(MockProperties properties) {
        this.properties = properties;
    }

    public SeedService.Request toService(SeedRequest request) {
        return new SeedService.Request(request.batchId(), request.offset(), request.count(), request.totalUsers(),
                Money.toMinor(request.initialBalance()), request.currency(), request.requiredSpaces(),
                request.credentialsValidUntil().toInstant());
    }

    public SeedService.Request toService(CustomSeedRequest request) {
        return new SeedService.Request(request.batch(), request.page().from(), request.page().size(),
                request.page().of(), request.wallet().openingCents(), request.wallet().currency(), request.slots(),
                request.loginUntil().toInstant());
    }

    public SeedResponse toStandard(SeedService.Page page) {
        Batch batch = page.batch();
        boolean login = properties.userLogin();
        return new SeedResponse(
                batch.id(),
                login ? batch.credentialsExpireAt() : null,
                new SeedResponse.Booking(true, batch.window().date(), Money.fromMinor(properties.priceMinor())),
                spaceIds().mapToObj(id -> new SeedResponse.Space(id, id)).toList(),
                page.accounts().stream()
                        .map(account -> new SeedResponse.User(
                                String.valueOf(account.userId()),
                                login ? Map.of("Authorization", "Bearer " + account.token()) : null,
                                new SeedResponse.Data(
                                        account.vehicleId(), Money.fromMinor(account.openingMinor()))))
                        .toList());
    }

    public CustomSeedResponse toCustom(SeedService.Page page) {
        Batch batch = page.batch();
        return new CustomSeedResponse(
                batch.credentialsExpireAt(),
                new CustomSeedResponse.Window(true, batch.window().date(), Money.fromMinor(properties.priceMinor())),
                spaceIds().mapToObj(id -> new CustomSeedResponse.Slot(id, id)).toList(),
                page.accounts().stream()
                        .map(account -> new CustomSeedResponse.Account(account.userId(), account.vehicleId(),
                                account.token(), Money.fromMinor(account.openingMinor())))
                        .toList());
    }

    private IntStream spaceIds() {
        return IntStream.rangeClosed(1, properties.spaces());
    }
}
