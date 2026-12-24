package com.kronos.benchmark.mock.parking.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.mock.parking.dto.DepositResponse;
import com.kronos.benchmark.mock.parking.dto.ReservationResponse;
import com.kronos.benchmark.mock.parking.model.Account;
import com.kronos.benchmark.mock.parking.model.Deposit;
import com.kronos.benchmark.mock.parking.model.Reservation;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class BusinessMapperTest {

    private final BusinessMapper mapper = Mappers.getMapper(BusinessMapper.class);

    @Test
    @DisplayName("cents become dollars with two decimals")
    void money() {
        assertThat(mapper.toResponse(new Deposit("d-1", 2_005), 12_000))
                .isEqualTo(new DepositResponse("d-1", new BigDecimal("20.05"), new BigDecimal("120.00")));
    }

    @Test
    @DisplayName("a reservation is answered with the vehicle of its account and the price")
    void reservation() {
        Reservation reservation =
                new Reservation("r-1", new Account(1, 2, "token", null, 10_000), 7, LocalDate.EPOCH);

        assertThat(mapper.toResponse(reservation, 1_000))
                .isEqualTo(new ReservationResponse("r-1", 7, 2, LocalDate.EPOCH, new BigDecimal("10.00")));
    }
}
