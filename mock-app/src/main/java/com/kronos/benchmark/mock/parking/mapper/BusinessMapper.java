package com.kronos.benchmark.mock.parking.mapper;

import com.kronos.benchmark.mock.common.mapper.MappingRules;
import com.kronos.benchmark.mock.common.mapper.Money;
import com.kronos.benchmark.mock.parking.dto.DepositResponse;
import com.kronos.benchmark.mock.parking.dto.ReservationResponse;
import com.kronos.benchmark.mock.parking.model.Deposit;
import com.kronos.benchmark.mock.parking.model.Reservation;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Answers of the business APIs. */
@Mapper(config = MappingRules.class, uses = {AccountFields.class, Money.class})
public interface BusinessMapper {

    @Mapping(target = "vehicleId", source = "reservation.account", qualifiedByName = "vehicleId")
    @Mapping(target = "price", source = "priceMinor", qualifiedByName = "fromMinor")
    ReservationResponse toResponse(Reservation reservation, long priceMinor);

    @Mapping(target = "amount", source = "deposit.amountMinor", qualifiedByName = "fromMinor")
    @Mapping(target = "balance", source = "balanceMinor", qualifiedByName = "fromMinor")
    DepositResponse toResponse(Deposit deposit, long balanceMinor);
}
