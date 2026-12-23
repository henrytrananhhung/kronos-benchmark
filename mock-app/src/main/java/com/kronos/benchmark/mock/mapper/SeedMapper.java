package com.kronos.benchmark.mock.mapper;

import com.kronos.benchmark.mock.config.MockProperties;
import com.kronos.benchmark.mock.dto.CustomSeedRequest;
import com.kronos.benchmark.mock.dto.CustomSeedResponse;
import com.kronos.benchmark.mock.dto.SeedRequest;
import com.kronos.benchmark.mock.dto.SeedResponse;
import com.kronos.benchmark.mock.model.Batch;
import com.kronos.benchmark.mock.service.SeedService;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.stream.IntStream;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Translates both seed formats to the same service call. The answers hand out login tokens, so they stay written out. */
@Mapper(config = MappingRules.class, uses = Money.class)
public interface SeedMapper {

    @Mapping(target = "openingMinor", source = "initialBalance", qualifiedByName = "toMinor")
    SeedService.Request toService(SeedRequest request);

    @Mapping(target = "batchId", source = "batch")
    @Mapping(target = "offset", source = "page.from")
    @Mapping(target = "count", source = "page.size")
    @Mapping(target = "totalUsers", source = "page.of")
    @Mapping(target = "openingMinor", source = "wallet.openingCents")
    @Mapping(target = "currency", source = "wallet.currency")
    @Mapping(target = "requiredSpaces", source = "slots")
    @Mapping(target = "credentialsValidUntil", source = "loginUntil")
    SeedService.Request toService(CustomSeedRequest request);

    default Instant toInstant(OffsetDateTime time) {
        return time.toInstant();
    }

    default SeedResponse toStandard(SeedService.Page page, MockProperties properties) {
        Batch batch = page.batch();
        boolean login = properties.userLogin();
        return new SeedResponse(
                batch.id(),
                login ? batch.credentialsExpireAt() : null,
                new SeedResponse.Booking(true, batch.window().date(), Money.fromMinor(properties.priceMinor())),
                spaceIds(properties).mapToObj(id -> new SeedResponse.Space(id, id)).toList(),
                page.accounts().stream()
                        .map(account -> new SeedResponse.User(
                                String.valueOf(account.userId()),
                                login ? Map.of("Authorization", "Bearer " + account.token()) : null,
                                new SeedResponse.Data(
                                        account.vehicleId(), Money.fromMinor(account.openingMinor()))))
                        .toList());
    }

    default CustomSeedResponse toCustom(SeedService.Page page, MockProperties properties) {
        Batch batch = page.batch();
        return new CustomSeedResponse(
                batch.credentialsExpireAt(),
                new CustomSeedResponse.Window(true, batch.window().date(), Money.fromMinor(properties.priceMinor())),
                spaceIds(properties).mapToObj(id -> new CustomSeedResponse.Slot(id, id)).toList(),
                page.accounts().stream()
                        .map(account -> new CustomSeedResponse.Account(account.userId(), account.vehicleId(),
                                account.token(), Money.fromMinor(account.openingMinor())))
                        .toList());
    }

    private static IntStream spaceIds(MockProperties properties) {
        return IntStream.rangeClosed(1, properties.spaces());
    }
}
