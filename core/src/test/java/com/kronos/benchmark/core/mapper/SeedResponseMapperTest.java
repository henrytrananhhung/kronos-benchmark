package com.kronos.benchmark.core.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.Examples;
import com.kronos.benchmark.core.exception.SeedResponseException;
import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.seed.SeedPage;
import com.kronos.benchmark.core.model.seed.SeededUser;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class SeedResponseMapperTest {

    private static final String BATCH = "run-1-trial";
    private static final String STANDARD = """
            {"batchId": "run-1-trial", "credentialsExpireAt": "2026-12-16T12:00:00Z",
             "booking": {"open": true, "date": "2026-12-17", "price": 10},
             "spaces": [{"spaceId": 12, "number": 12}],
             "users": [{"userId": 1001, "headers": {"Authorization": "Bearer secret-token"},
                        "data": {"vehicleId": 2001, "initialBalance": 100}}]}""";
    private static final String CUSTOM = """
            {"loginValidUntil": "2026-12-16T12:00:00Z",
             "window": {"isOpen": true, "day": "2026-12-17", "fee": 10.00},
             "slots": [{"ref": 12, "label": 12}],
             "accounts": [{"id": 1001, "car_id": 2001, "accessToken": "secret-token", "balance": 100}]}""";

    private final SeedResponseMapper standard = new SeedResponseMapper(Examples.configuration("standard-seed"));
    private final SeedResponseMapper custom = new SeedResponseMapper(Examples.configuration("custom-seed"));

    @Test
    void bothFormatsGiveTheSameNormalizedUser() {
        SeedPage fromStandard = standard.map(json(STANDARD), BATCH);
        SeedPage fromCustom = custom.map(json(CUSTOM), BATCH);

        for (SeedPage page : new SeedPage[] {fromStandard, fromCustom}) {
            SeededUser user = page.users().getFirst();
            assertThat(user.userId()).isEqualTo("1001");
            assertThat(user.headers()).isEqualTo(Map.of("Authorization", "Bearer secret-token"));
            assertThat(user.data().path("vehicleId").isInt()).isTrue();
            assertThat(user.initialBalanceMinor()).isEqualTo(10_000);
            assertThat(page.booking().priceMinor()).isEqualTo(1_000);
            assertThat(page.booking().date()).isEqualTo(LocalDate.of(2026, 12, 17));
            assertThat(page.credentialsExpireAt()).isEqualTo(Instant.parse("2026-12-16T12:00:00Z"));
            assertThat(page.spaces().getFirst().spaceId().isInt()).isTrue();
        }
    }

    @Test
    void userTextNeverContainsLoginData() {
        assertThat(standard.map(json(STANDARD), BATCH).toString()).contains("1001").doesNotContain("secret-token");
    }

    @Test
    void namesTheMappingThatDoesNotFit() {
        assertThatThrownBy(() -> custom.map(json(CUSTOM.replace("car_id", "carId")), BATCH))
                .isInstanceOf(SeedResponseException.class)
                .hasMessageContaining("users/data/vehicleId")
                .hasMessageContaining("/car_id")
                .hasMessageNotContaining("secret-token");
    }

    @Test
    void refusesIncompleteOrWrongAnswers() {
        assertThatThrownBy(() -> standard.map(json(STANDARD.replace("\"booking\"", "\"window\"")), BATCH))
                .hasMessageContaining("booking");
        assertThatThrownBy(() -> standard.map(json(STANDARD), "run-2-trial")).hasMessageContaining("another batch");
        assertThatThrownBy(() -> standard.map(json(STANDARD.replace("2026-12-17", "2026-02-30")), BATCH))
                .hasMessageContaining("date");
    }

    @Test
    void refusesDangerousLoginHeadersWithoutRepeatingTheirValue() {
        String lineBreak = STANDARD.replace("Bearer secret-token", "Bearer secret-token\\r\\nX-Admin: true");
        String host = STANDARD.replace("\"Authorization\"", "\"Host\"");

        assertThatThrownBy(() -> standard.map(json(lineBreak), BATCH))
                .isInstanceOf(SeedResponseException.class)
                .hasMessageNotContaining("secret-token");
        assertThatThrownBy(() -> standard.map(json(host), BATCH)).hasMessageContaining("protected header Host");
    }

    private static JsonNode json(String text) {
        return JsonMappers.standard().readTree(text);
    }

    @Test
    @DisplayName("without a login, users have no headers and the answer needs no expiry; headers in it are not sent")
    void withoutLogin() {
        SeedResponseMapper none = new SeedResponseMapper(Examples.configuration("no-login"));
        String bare = STANDARD.replace("\"credentialsExpireAt\": \"2026-12-16T12:00:00Z\",", "")
                .replace("\"headers\": {\"Authorization\": \"Bearer secret-token\"},", "");

        SeedPage page = none.map(json(bare), BATCH);
        assertThat(page.credentialsExpireAt()).isNull();
        assertThat(page.users().getFirst().headers()).isEmpty();
        assertThat(page.users().getFirst().initialBalanceMinor()).isEqualTo(10_000);
        assertThat(none.map(json(STANDARD), BATCH).users().getFirst().headers()).isEmpty();
    }

    @Test
    @DisplayName("with a login, a user without login header or an answer without expiry is refused")
    void loginNeeded() {
        String noHeaders = STANDARD.replace("\"headers\": {\"Authorization\": \"Bearer secret-token\"},", "");
        String noExpiry = STANDARD.replace("\"credentialsExpireAt\": \"2026-12-16T12:00:00Z\",", "");

        assertThatThrownBy(() -> standard.map(json(noHeaders), BATCH)).isInstanceOf(SeedResponseException.class)
                .hasMessageContaining("User 1001 has no login header");
        assertThatThrownBy(() -> standard.map(json(noExpiry), BATCH)).isInstanceOf(SeedResponseException.class)
                .hasMessageContaining("credentialsExpireAt");
    }
}
