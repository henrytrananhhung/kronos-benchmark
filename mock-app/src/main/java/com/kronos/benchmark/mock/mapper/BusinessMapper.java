package com.kronos.benchmark.mock.mapper;

import com.kronos.benchmark.mock.dto.DepositResponse;
import com.kronos.benchmark.mock.dto.ReservationResponse;
import com.kronos.benchmark.mock.model.Deposit;
import com.kronos.benchmark.mock.model.Reservation;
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
