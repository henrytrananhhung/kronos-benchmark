package com.kronos.benchmark.mock.service;

import com.kronos.benchmark.mock.config.ParkingProperties;
import com.kronos.benchmark.mock.dto.AuditPageResponse;
import com.kronos.benchmark.mock.dto.AuditRequest;
import com.kronos.benchmark.mock.dto.AuditSection;
import com.kronos.benchmark.mock.dto.AuditStatusResponse;
import com.kronos.benchmark.mock.exception.ApiException;
import com.kronos.benchmark.mock.mapper.ManagementMapper;
import com.kronos.benchmark.mock.model.AuditSummary;
import com.kronos.benchmark.mock.model.Fault;
import com.kronos.benchmark.mock.model.FinishedJob;
import com.kronos.benchmark.mock.model.JobType;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Builds the audit answers from the stored facts. */
@Service
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class AuditReportService {

    private static final int DEFAULT_LIMIT = 1000;
    /** Open operations that {@link Fault#CONTRADICTING_STATUS} makes up. */
    private static final int CONTRADICTION = 5;
    private static final int REFUSED_QUESTIONS = 2;

    private final AuditService audit;
    private final ManagementMapper mapper;
    private final ParkingProperties properties;
    private final FaultInjector faults;
    private final Clock clock;
    /** Questions for the status of each batch, only for {@link Fault#BUSY_AUDIT}. */
    private final Map<String, Integer> questions = new ConcurrentHashMap<>();

    public AuditStatusResponse status(String batchId) {
        AuditSummary summary = audit.summary(batchId);
        boolean known = summary.batch() != null;
        requireAvailable(batchId, known);
        boolean contradicts = known && faults.isEnabled(Fault.CONTRADICTING_STATUS);
        boolean money = !faults.isEnabled(Fault.MISSING_AUDIT_EVIDENCE);
        Instant now = clock.instant();
        return new AuditStatusResponse(
                batchId,
                AuditSection.STATUS,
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
            case RESERVATIONS -> mapper.toReservations(audit.reservations(request.batchId()));
            case CHARGES -> faults.isEnabled(Fault.MISSING_AUDIT_EVIDENCE) ? List.of()
                    : mapper.toCharges(audit.charges(request.batchId()));
            case ACCOUNTS -> faults.isEnabled(Fault.MISSING_AUDIT_EVIDENCE)
                    ? mapper.toAccountsWithoutMoney(audit.accounts(request.batchId()))
                    : mapper.toAccounts(audit.accounts(request.batchId()));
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
        List<FinishedJob> finished = audit.finishedJobs(batchId);
        List<AuditPageResponse.Operation> operations = new ArrayList<>(mapper.toOperations(finished));
        if (operations.isEmpty()) {
            return operations;
        }
        operations.set(0, withMistakes(operations.getFirst(), finished.getFirst().job().type()));
        if (faults.isEnabled(Fault.LOST_OPERATION)) {
            operations.removeFirst();
        }
        if (faults.isEnabled(Fault.CONTRADICTING_OPERATION) && !operations.isEmpty()) {
            AuditPageResponse.Operation one = operations.getFirst();
            boolean success = one.outcome().equals("SUCCESS");
            operations.add(one.toBuilder().outcome(success ? "REJECTED" : "SUCCESS").reason(success ? "OTHER" : null)
                    .reservationId(null).build());
        }
        return operations;
    }

    private AuditPageResponse.Operation withMistakes(AuditPageResponse.Operation row, JobType type) {
        AuditPageResponse.Operation.OperationBuilder wrong = row.toBuilder();
        if (faults.isEnabled(Fault.WRONG_OPERATION_TYPE)) {
            wrong.type(otherThan(type).name());
        }
        if (faults.isEnabled(Fault.WRONG_OPERATION_USER)) {
            wrong.userId("another-user");
        }
        if (faults.isEnabled(Fault.IMPOSSIBLE_COMPLETION)) {
            wrong.completedAt(row.completedAt().minus(1, ChronoUnit.HOURS));
        }
        return wrong.build();
    }

    private static JobType otherThan(JobType type) {
        return type == JobType.RESERVE ? JobType.DEPOSIT : JobType.RESERVE;
    }
}
