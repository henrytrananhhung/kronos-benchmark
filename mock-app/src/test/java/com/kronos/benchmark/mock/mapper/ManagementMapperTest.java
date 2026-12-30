package com.kronos.benchmark.mock.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.mock.dto.AuditPageResponse;
import com.kronos.benchmark.mock.dto.CleanupResponse;
import com.kronos.benchmark.mock.model.Account;
import com.kronos.benchmark.mock.model.AccountFacts;
import com.kronos.benchmark.mock.model.Charge;
import com.kronos.benchmark.mock.model.ChargeFacts;
import com.kronos.benchmark.mock.model.DeletedData;
import com.kronos.benchmark.mock.model.FinishedJob;
import com.kronos.benchmark.mock.model.Job;
import com.kronos.benchmark.mock.model.JobType;
import com.kronos.benchmark.mock.model.Reservation;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

/** Every value differs from the others, so that a mixed-up field is noticed. */
class ManagementMapperTest {

    private static final Account ACCOUNT = new Account(1, 2, "secret-login-token", null, 10_000);

    private final ManagementMapper mapper = Mappers.getMapper(ManagementMapper.class);

    @Test
    @DisplayName("reservations and charges name the user and keep their amounts in cents")
    void facts() {
        assertThat(mapper.toReservations(List.of(new Reservation("r-1", ACCOUNT, 7, LocalDate.EPOCH))))
                .containsExactly(new AuditPageResponse.Reservation("r-1", "1", 2, 7, LocalDate.EPOCH));
        assertThat(mapper.toCharges(List.of(new ChargeFacts(ACCOUNT, new Charge("c-1", "r-1", 1_000)))))
                .containsExactly(new AuditPageResponse.Charge("c-1", "1", "r-1", 1_000));
    }

    @Test
    @DisplayName("an account is reported with all its amounts, or with none when the application cannot report money")
    void accounts() {
        List<AccountFacts> facts = List.of(new AccountFacts(ACCOUNT, 3, 4_000, 5_000, 6_000));

        assertThat(mapper.toAccounts(facts))
                .containsExactly(new AuditPageResponse.Account("1", 2, 10_000L, 3, 4_000L, 5_000L, 6_000L));
        assertThat(mapper.toAccountsWithoutMoney(facts))
                .containsExactly(new AuditPageResponse.Account("1", 2, null, null, null, null, null));
    }

    @Test
    @DisplayName("an accepted request is reported with its outcome, whether it succeeded or was refused")
    void operations() {
        Job reserve = new Job(JobType.RESERVE, "q-1", ACCOUNT, 7, null, Instant.EPOCH);
        Job deposit = new Job(JobType.DEPOSIT, "q-2", ACCOUNT, null, 2_000L, Instant.EPOCH);
        Instant completed = Instant.EPOCH.plusSeconds(5);

        assertThat(mapper.toOperations(List.of(new FinishedJob(reserve, false, "SPACE_TAKEN", null, completed),
                new FinishedJob(deposit, true, null, null, completed)))).containsExactly(
                new AuditPageResponse.Operation(
                        "q-1", "RESERVE", "1", 7, null, "REJECTED", "SPACE_TAKEN", null, completed),
                new AuditPageResponse.Operation("q-2", "DEPOSIT", "1", null, 2_000L, "SUCCESS", null, null, completed));
        assertThat(mapper.toRow(new FinishedJob(reserve, true, null, "r-1", completed)).reservationId())
                .isEqualTo("r-1");
    }

    @Test
    @DisplayName("a finished cleanup says what it deleted and that nothing remains")
    void cleanup() {
        assertThat(mapper.toResponse("batch-1", new DeletedData(50, 30))).isEqualTo(new CleanupResponse(
                "batch-1", "CLEAN", new CleanupResponse.Deleted(50, 30), new CleanupResponse.Remaining(0, 0, 0)));
    }
}
