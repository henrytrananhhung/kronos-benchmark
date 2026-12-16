package com.kronos.benchmark.mock.service;

import com.kronos.benchmark.mock.config.MockProperties;
import com.kronos.benchmark.mock.dto.AuditPageResponse;
import com.kronos.benchmark.mock.dto.AuditRequest;
import com.kronos.benchmark.mock.dto.AuditStatusResponse;
import com.kronos.benchmark.mock.model.Fault;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

/** Builds the audit answers from the stored facts. */
@Service
public class AuditReportService {

    private static final int DEFAULT_LIMIT = 1000;

    private final AuditService audit;
    private final MockProperties properties;
    private final FaultInjector faults;
    private final Clock clock;

    public AuditReportService(AuditService audit, MockProperties properties, FaultInjector faults, Clock clock) {
        this.audit = audit;
        this.properties = properties;
        this.faults = faults;
        this.clock = clock;
    }

    public AuditStatusResponse status(String batchId) {
        AuditService.Summary summary = audit.summary(batchId);
        boolean known = summary.batch() != null;
        boolean money = !faults.isEnabled(Fault.MISSING_AUDIT_EVIDENCE);
        Instant now = clock.instant();
        return new AuditStatusResponse(
                batchId,
                AuditRequest.Section.STATUS,
                summary.outstanding() == 0,
                summary.outstanding(),
                now,
                now,
                "memory",
                known ? summary.batch().window().date() : null,
                known ? properties.priceMinor() : null,
                known ? properties.currency() : null,
                new AuditStatusResponse.Totals(
                        summary.reservations(), money ? summary.charges() : 0, summary.accounts(), 0),
                summary.otherReservations(),
                new AuditStatusResponse.Evidence(
                        money ? "TRANSACTIONS" : "UNAVAILABLE", money ? "AVAILABLE" : "UNAVAILABLE"));
    }

    public AuditPageResponse page(AuditRequest request) {
        List<?> all = switch (request.section()) {
            case RESERVATIONS -> audit.reservations(request.batchId()).stream()
                    .map(item -> new AuditPageResponse.Reservation(item.reservationId(),
                            String.valueOf(item.account().userId()), item.account().vehicleId(), item.spaceId(),
                            item.date()))
                    .toList();
            case CHARGES -> faults.isEnabled(Fault.MISSING_AUDIT_EVIDENCE) ? List.of() : charges(request.batchId());
            case ACCOUNTS -> accounts(request.batchId());
            // This application finishes everything before it answers, so there is no background work to report.
            case STATUS, OPERATIONS -> List.of();
        };
        int from = request.cursor() == null ? 0 : Math.min(Integer.parseInt(request.cursor()), all.size());
        int to = Math.min(from + (request.limit() == null ? DEFAULT_LIMIT : request.limit()), all.size());
        return new AuditPageResponse(request.batchId(), request.section(), all.subList(from, to),
                to < all.size() ? String.valueOf(to) : null);
    }

    private List<?> charges(String batchId) {
        return audit.charges(batchId).stream()
                .map(item -> new AuditPageResponse.Charge(item.charge().chargeId(),
                        String.valueOf(item.account().userId()), item.charge().reservationId(),
                        item.charge().amountMinor()))
                .toList();
    }

    private List<?> accounts(String batchId) {
        boolean money = !faults.isEnabled(Fault.MISSING_AUDIT_EVIDENCE);
        return audit.accounts(batchId).stream()
                .map(item -> new AuditPageResponse.Account(
                        String.valueOf(item.account().userId()),
                        item.account().vehicleId(),
                        money ? item.account().openingMinor() : null,
                        money ? item.depositCount() : null,
                        money ? item.depositMinor() : null,
                        money ? item.chargedMinor() : null,
                        money ? item.closingMinor() : null))
                .toList();
    }
}
