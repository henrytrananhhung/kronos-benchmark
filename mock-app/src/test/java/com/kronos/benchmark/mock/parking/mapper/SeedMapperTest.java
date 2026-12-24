package com.kronos.benchmark.mock.parking.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.mock.common.exception.ApiException;
import com.kronos.benchmark.mock.parking.dto.CustomSeedRequest;
import com.kronos.benchmark.mock.parking.dto.SeedRequest;
import com.kronos.benchmark.mock.parking.service.SeedService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class SeedMapperTest {

    private static final OffsetDateTime UNTIL = OffsetDateTime.parse("2026-12-23T12:00:00+07:00");
    private static final SeedService.Request EXPECTED = new SeedService.Request("batch-1", 10, 20, 30, 10_050, "USD", 80,
            Instant.parse("2026-12-23T05:00:00Z"));

    private final SeedMapper mapper = Mappers.getMapper(SeedMapper.class);

    private static SeedRequest standard(String balance) {
        return new SeedRequest("run-1", "batch-1", 10, 20, 30, new BigDecimal(balance), "USD", 80, UNTIL);
    }

    @Test
    @DisplayName("both seed formats become the same service call, with money in cents and time in UTC")
    void bothFormats() {
        assertThat(mapper.toService(standard("100.50"))).isEqualTo(EXPECTED);
        assertThat(mapper.toService(new CustomSeedRequest("batch-1", new CustomSeedRequest.Page(10, 20, 30),
                new CustomSeedRequest.Wallet(10_050, "USD"), 80, UNTIL))).isEqualTo(EXPECTED);
    }

    @Test
    @DisplayName("an amount with more than two decimals is refused and never rounded")
    void tooManyDecimals() {
        assertThatThrownBy(() -> mapper.toService(standard("100.505"))).isInstanceOf(ApiException.class)
                .hasMessage("Amounts have at most two decimals");
        assertThat(mapper.toService(standard("100.500")).openingMinor()).isEqualTo(10_050);
    }
}
