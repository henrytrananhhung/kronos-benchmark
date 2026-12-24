package com.kronos.benchmark.mock.parking.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The accessors are generated, so this test keeps the login token out of answers and logs. */
class AccountTest {

    private static final String TOKEN = "secret-login-token";

    private final Batch batch = new Batch("batch-1", 1, 10_000,
            new BookingWindow(LocalDate.EPOCH, Instant.EPOCH), Instant.EPOCH);
    private final Account account = new Account(1, 2, TOKEN, batch, 10_000);

    @Test
    @DisplayName("the login token appears neither in the text nor in the JSON of an account or its batch")
    void token() {
        batch.accounts().put(0, account);
        JsonMapper mapper = JsonMapper.builder().build();

        assertThat(account.token()).isEqualTo(TOKEN);
        assertThat(account.toString()).isEqualTo("Account[userId=1]");
        assertThat(batch.toString()).doesNotContain(TOKEN);
        assertThat(mapper.writeValueAsString(account)).doesNotContain(TOKEN);
        assertThat(mapper.writeValueAsString(batch)).doesNotContain(TOKEN);
    }
}
