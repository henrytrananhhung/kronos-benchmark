package com.kronos.benchmark.mock.parking.mapper;

import com.kronos.benchmark.mock.common.mapper.MappingRules;
import com.kronos.benchmark.mock.parking.dto.AuditPageResponse;
import com.kronos.benchmark.mock.parking.dto.CleanupResponse;
import com.kronos.benchmark.mock.parking.model.Job;
import com.kronos.benchmark.mock.parking.model.Reservation;
import com.kronos.benchmark.mock.parking.service.AuditService;
import com.kronos.benchmark.mock.parking.service.CleanupService;
import java.util.List;
import org.mapstruct.IterableMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

/** Answers of the management API: the rows of the audit, as the application has stored them, and the cleanup. */
@Mapper(config = MappingRules.class, uses = AccountFields.class)
public interface ManagementMapper {

    List<AuditPageResponse.Reservation> toReservations(List<Reservation> reservations);

    @Mapping(target = "userId", source = "account", qualifiedByName = "userId")
    @Mapping(target = "vehicleRef", source = "account", qualifiedByName = "vehicleId")
    AuditPageResponse.Reservation toRow(Reservation reservation);

    List<AuditPageResponse.Charge> toCharges(List<AuditService.ChargeFacts> charges);

    @Mapping(target = "userId", source = "account", qualifiedByName = "userId")
    @Mapping(target = "chargeId", source = "charge.chargeId")
    @Mapping(target = "reservationId", source = "charge.reservationId")
    @Mapping(target = "amountMinor", source = "charge.amountMinor")
    AuditPageResponse.Charge toRow(AuditService.ChargeFacts facts);

    @IterableMapping(qualifiedByName = "withMoney")
    List<AuditPageResponse.Account> toAccounts(List<AuditService.AccountFacts> accounts);

    @IterableMapping(qualifiedByName = "withoutMoney")
    List<AuditPageResponse.Account> toAccountsWithoutMoney(List<AuditService.AccountFacts> accounts);

    @Named("withMoney")
    @Mapping(target = "userId", source = "account", qualifiedByName = "userId")
    @Mapping(target = "vehicleRef", source = "account", qualifiedByName = "vehicleId")
    @Mapping(target = "openingMinor", source = "account", qualifiedByName = "openingMinor")
    AuditPageResponse.Account toRow(AuditService.AccountFacts facts);

    @Named("withoutMoney")
    @Mapping(target = "userId", source = "account", qualifiedByName = "userId")
    @Mapping(target = "vehicleRef", source = "account", qualifiedByName = "vehicleId")
    @Mapping(target = "openingMinor", ignore = true)
    @Mapping(target = "depositCount", ignore = true)
    @Mapping(target = "depositMinor", ignore = true)
    @Mapping(target = "chargedMinor", ignore = true)
    @Mapping(target = "closingMinor", ignore = true)
    AuditPageResponse.Account toRowWithoutMoney(AuditService.AccountFacts facts);

    List<AuditPageResponse.Operation> toOperations(List<Job.Finished> jobs);

    @Mapping(target = "correlationId", source = "job.requestId")
    @Mapping(target = "type", source = "job.type")
    @Mapping(target = "userId", source = "job.account", qualifiedByName = "userId")
    @Mapping(target = "spaceId", source = "job.spaceId")
    @Mapping(target = "amountMinor", source = "job.amount")
    @Mapping(target = "outcome", source = "success", qualifiedByName = "outcome")
    AuditPageResponse.Operation toRow(Job.Finished finished);

    default String toName(Job.Type type) {
        return type.name();
    }

    @Named("outcome")
    default String toOutcome(boolean success) {
        return success ? "SUCCESS" : "REJECTED";
    }

    /** The cleanup deletes everything or fails, so nothing remains. */
    @Mapping(target = "status", constant = "CLEAN")
    @Mapping(target = "remaining", expression = "java(new CleanupResponse.Remaining(0, 0, 0))")
    CleanupResponse toResponse(String batchId, CleanupService.Deleted deleted);
}
