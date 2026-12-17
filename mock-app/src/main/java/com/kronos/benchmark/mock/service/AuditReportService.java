package com.kronos.benchmark.mock.service;

import com.kronos.benchmark.mock.config.MockProperties;
import com.kronos.benchmark.mock.dto.AuditPageResponse;
import com.kronos.benchmark.mock.dto.AuditRequest;
import com.kronos.benchmark.mock.dto.AuditStatusResponse;
import com.kronos.benchmark.mock.exception.ApiException;
import com.kronos.benchmark.mock.model.Fault;
import com.kronos.benchmark.mock.model.Job;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Builds the audit answers from the stored facts. */
@Service
public class AuditReportService {

    private static final int DEFAULT_LIMIT = 1000;
    /** Open operations that {@link Fault#CONTRADICTING_STATUS} makes up. */
    private static final int CONTRADICTION = 5;
    private static final int REFUSED_QUESTIONS = 2;

    private final AuditService audit;
    private final MockProperties properties;
    private final FaultInjector faults;
    private final Clock clock;
    /** Questions for the status of each batch, only for {@link Fault#BUSY_AUDIT}. */
    private final Map<String, Integer> questions = new ConcurrentHashMap<>();

    public AuditReportService(AuditService audit, MockProperties properties, FaultInjector faults, Clock clock) {
        this.audit = audit;
        this.properties = properties;
        this.faults = faults;
        this.clock = clock;
    }

    public AuditStatusResponse status(String batchId) {
        AuditService.Summary summary = audit.summary(batchId);
        boolean known = summary.batch() != null;
        requireAvailable(batchId, known);
        boolean contradicts = known && faults.isEnabled(Fault.CONTRADICTING_STATUS);
        boolean money = !faults.isEnabled(Fault.MISSING_AUDIT_EVIDENCE);
        Instant now = clock.instant();
        return new AuditStatusResponse(
                batchId,
                AuditRequest.Section.STATUS,
                summary.outstanding() == 0,
                contradicts ? CONTRADICTION : summary.outstanding(),
                now,
                now,
                "memory",
                known ? summary.batch().window().date() : null,
                known ? properties.priceMinor() : null,
                known ? properties.currency() : null,
                new AuditStatusResponse.Totals(
                        summary.reservations(), money ? summary.charges() : 0, summary.accounts(),
                        summary.operations() == 0 ? 0 : operations(batchId).size()),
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
            case OPERATIONS -> operations(request.batchId());
            case STATUS -> List.of();
        };
        int from = request.cursor() == null ? 0 : Math.min(Integer.parseInt(request.cursor()), all.size());
        int to = Math.min(from + (request.limit() == null ? DEFAULT_LIMIT : request.limit()), all.size());
        return new AuditPageResponse(request.batchId(), request.section(), all.subList(from, to),
                to < all.size() ? String.valueOf(to) : null);
    }

    /** Cleanup is confirmed with an audit, so an unknown batch always gets its answer. */
    private void requireAvailable(String batchId, boolean known) {
        if (known && (faults.isEnabled(Fault.NO_AUDIT) || faults.isEnabled(Fault.BUSY_AUDIT)
                && questions.merge(batchId, 1, Integer::sum) <= REFUSED_QUESTIONS)) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "BUSY", "The audit is not available");
        }
    }

    /** The mistakes depend on the position, so that every page of the same batch is the same when it is repeated. */
    private List<AuditPageResponse.Operation> operations(String batchId) {
        List<AuditPageResponse.Operation> operations = new ArrayList<>();
        for (Job.Finished finished : audit.finishedJobs(batchId)) {
            Job job = finished.job();
            boolean first = operations.isEmpty();
            boolean other = first && faults.isEnabled(Fault.WRONG_OPERATION_TYPE);
            operations.add(new AuditPageResponse.Operation(job.requestId(),
                    (other ? otherThan(job.type()) : job.type()).name(),
                    first && faults.isEnabled(Fault.WRONG_OPERATION_USER) ? "another-user"
                            : String.valueOf(job.account().userId()),
                    job.spaceId(), job.amount(), finished.success() ? "SUCCESS" : "REJECTED", finished.reason(),
                    finished.reservationId(),
                    first && faults.isEnabled(Fault.IMPOSSIBLE_COMPLETION)
                            ? finished.completedAt().minus(1, ChronoUnit.HOURS) : finished.completedAt()));
        }
        if (faults.isEnabled(Fault.LOST_OPERATION) && !operations.isEmpty()) {
            operations.removeFirst();
        }
        if (faults.isEnabled(Fault.CONTRADICTING_OPERATION) && !operations.isEmpty()) {
            AuditPageResponse.Operation one = operations.getFirst();
            boolean success = one.outcome().equals("SUCCESS");
            operations.add(new AuditPageResponse.Operation(one.correlationId(), one.type(), one.userId(),
                    one.spaceId(), one.amountMinor(), success ? "REJECTED" : "SUCCESS", success ? "OTHER" : null, null,
                    one.completedAt()));
        }
        return operations;
    }

    private static Job.Type otherThan(Job.Type type) {
        return type == Job.Type.RESERVE ? Job.Type.DEPOSIT : Job.Type.RESERVE;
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
