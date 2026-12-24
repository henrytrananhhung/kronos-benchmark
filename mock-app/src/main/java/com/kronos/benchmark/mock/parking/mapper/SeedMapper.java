package com.kronos.benchmark.mock.parking.mapper;

import com.kronos.benchmark.mock.common.mapper.MappingRules;
import com.kronos.benchmark.mock.common.mapper.Money;
import com.kronos.benchmark.mock.parking.config.ParkingProperties;
import com.kronos.benchmark.mock.parking.dto.CustomSeedRequest;
import com.kronos.benchmark.mock.parking.dto.CustomSeedResponse;
import com.kronos.benchmark.mock.parking.dto.SeedRequest;
import com.kronos.benchmark.mock.parking.dto.SeedResponse;
import com.kronos.benchmark.mock.parking.model.Batch;
import com.kronos.benchmark.mock.parking.model.SeedOrder;
import com.kronos.benchmark.mock.parking.model.SeededPage;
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
    SeedOrder toService(SeedRequest request);

    @Mapping(target = "batchId", source = "batch")
    @Mapping(target = "offset", source = "page.from")
    @Mapping(target = "count", source = "page.size")
    @Mapping(target = "totalUsers", source = "page.of")
    @Mapping(target = "openingMinor", source = "wallet.openingCents")
    @Mapping(target = "currency", source = "wallet.currency")
    @Mapping(target = "requiredSpaces", source = "slots")
    @Mapping(target = "credentialsValidUntil", source = "loginUntil")
    SeedOrder toService(CustomSeedRequest request);

    default Instant toInstant(OffsetDateTime time) {
        return time.toInstant();
    }

    /** @param login whether the business APIs need a login; without one the answer has no token */
    default SeedResponse toStandard(SeededPage page, ParkingProperties properties, boolean login) {
        Batch batch = page.batch();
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

    default CustomSeedResponse toCustom(SeededPage page, ParkingProperties properties) {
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

    private static IntStream spaceIds(ParkingProperties properties) {
        return IntStream.rangeClosed(1, properties.spaces());
    }
}
