package com.kronos.benchmark.worker.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.run.Preset;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.seed.SeededSpace;
import com.kronos.benchmark.worker.FakeParticipant;
import com.kronos.benchmark.worker.TestData;
import com.kronos.benchmark.worker.model.Cancellation;
import com.kronos.benchmark.worker.model.Limits;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.model.SeededBatch;
import java.time.Instant;
import java.util.List;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The benchmark starts only with the agreed price and with exactly the spaces 1 to 80. */
class SeederTest {

    private static final Instant LOGIN_UNTIL = Instant.parse("2026-12-16T11:00:00Z");
    private static final int PAGE = 250;

    private final FakeParticipant application = new FakeParticipant();

    @AfterEach
    void stop() {
        application.close();
    }

    private SeededBatch seed(Preset preset, Workload workload) {
        RunSpec spec = new RunSpec("1", ParkingBenchmark.DEFINITION, "run-1", Instant.EPOCH, preset, 1, 10_000,
                Limits.PROPOSED, List.of(workload), JsonMappers.standard().createObjectNode());
        return new Seeder(Participant.connect(TestData.configuration("standard-seed", application.baseUrl()),
                TestData.key(), TestData.LOCAL_TARGETS).management(), new Cancellation()).seed(spec, workload, LOGIN_UNTIL);
    }

    private SeededBatch seed(String example, Preset preset, Workload workload) {
        RunSpec spec = new RunSpec("1", ParkingBenchmark.DEFINITION, "run-1", Instant.EPOCH, preset, 1, 10_000,
                Limits.PROPOSED, List.of(workload), JsonMappers.standard().createObjectNode());
        return new Seeder(Participant.connect(TestData.configuration(example, application.baseUrl()),
                TestData.key(), TestData.LOCAL_TARGETS).management(), new Cancellation()).seed(spec, workload, LOGIN_UNTIL);
    }

    /** A seed answer of an application whose business APIs need no login: no headers and no expiry. */
    private static String answerWithoutLogin(int users) {
        return "{\"batchId\":\"run-1-trial\",\"booking\":{\"open\":true,\"date\":\"2026-12-17\",\"price\":10},"
                + "\"spaces\":" + normal() + ",\"users\":" + IntStream.range(0, users)
                        .mapToObj(i -> "{\"userId\":" + i + ",\"data\":{\"vehicleId\":" + i + ",\"initialBalance\":100}}")
                        .collect(Collectors.joining(",", "[", "]")) + "}";
    }

    private SeededBatch trial() {
        return seed(Preset.TRIAL, Workload.trial(5, 10, 5, 10, 10));
    }

    private static String spaces(IntFunction<String> id, IntStream numbers) {
        return numbers.mapToObj(i -> "{\"spaceId\":" + id.apply(i) + ",\"number\":" + i + "}")
                .collect(Collectors.joining(",", "[", "]"));
    }

    private static String normal() {
        return spaces(String::valueOf, IntStream.rangeClosed(1, 80));
    }

    private static String answer(String batch, String price, String spaces, int firstUser, int users) {
        return "{\"batchId\":\"" + batch + "\",\"credentialsExpireAt\":\"2026-12-16T12:00:00Z\","
                + "\"booking\":{\"open\":true,\"date\":\"2026-12-17\",\"price\":" + price + "},\"spaces\":" + spaces
                + ",\"users\":" + IntStream.range(firstUser, firstUser + users)
                        .mapToObj(i -> "{\"userId\":" + i + ",\"headers\":{\"Authorization\":\"Bearer t" + i
                                + "\"},\"data\":{\"initialBalance\":100}}")
                        .collect(Collectors.joining(",", "[", "]")) + "}";
    }

    private void answerRace(String price, String laterSpaces) {
        for (int first = 0; first < 1_000; first += PAGE) {
            application.answer(200, answer("run-1-race", price, first == 0 ? normal() : laterSpaces, first, PAGE));
        }
    }

    /** Participants copy these files. A benchmark would accept each of them for the trial that the guide describes. */
    @ParameterizedTest(name = "{0} with {1}")
    @CsvSource({"standard-seed,complete-standard,true", "custom-seed,complete-custom,true",
        "no-login,complete-no-login,false", "no-authentication,complete-no-login,false"})
    @DisplayName("the published complete seed answers pass every check of a real trial")
    void completeExamples(String configuration, String seedAnswer, boolean login) {
        application.answer(200, TestData.text("seed-responses/" + seedAnswer));
        Workload trial = Workload.trial(50, 20, 15, 20, 40);
        RunSpec spec = new RunSpec("1", ParkingBenchmark.DEFINITION, "20261216-101500-a1b2c3", Instant.EPOCH,
                Preset.TRIAL, 1, 10_000, Limits.PROPOSED, List.of(trial), JsonMappers.standard().createObjectNode());

        SeededBatch batch = new Seeder(Participant.connect(
                TestData.configuration(configuration, application.baseUrl()), TestData.key(), TestData.LOCAL_TARGETS).management(),
                new Cancellation()).seed(spec, trial, LOGIN_UNTIL);

        assertThat(batch.users()).hasSize(50).allSatisfy(user -> {
            assertThat(user.headers().isEmpty()).isEqualTo(!login);
            assertThat(user.data().path("vehicleId").asInt()).isBetween(2001, 2050);
        });
        assertThat(batch.spaces()).hasSize(80);
        assertThat(batch.booking().priceMinor()).isEqualTo(1_000);
    }

    @ParameterizedTest
    @ValueSource(strings = {"9.99", "10.01", "12", "1000"})
    @DisplayName("an official preset refuses another price than USD 10, before more users are created")
    void officialPrice(String price) {
        answerRace(price, normal());

        assertThatThrownBy(() -> seed(Preset.RACE, Workload.race(1_000))).hasMessageContaining("price of USD 10.00");
        assertThat(application.received()).hasSize(1);
    }

    @Test
    @DisplayName("an official preset accepts USD 10")
    void rightPrice() {
        answerRace("10.00", normal());

        SeededBatch batch = seed(Preset.RACE, Workload.race(1_000));
        assertThat(batch.users()).hasSize(1_000);
        assertThat(batch.booking().priceMinor()).isEqualTo(1_000);
    }

    @Test
    @DisplayName("a trial accepts another price")
    void trialPrice() {
        application.answer(200, answer("run-1-trial", "2.50", normal(), 0, 5));

        assertThat(trial().booking().priceMinor()).isEqualTo(250);
    }

    @Test
    @DisplayName("space IDs may be any number or text, in any order")
    void anyIds() {
        for (IntFunction<String> id : List.<IntFunction<String>>of(
                i -> String.valueOf(90_000 - i), i -> "\"level-B/" + i + "\"", i -> i % 2 == 0 ? "" + i : "\"A" + i + "\"")) {
            try (FakeParticipant other = new FakeParticipant()) {
                other.answer(200, answer("run-1-trial", "10",
                        spaces(id, IntStream.rangeClosed(1, 80).map(i -> 81 - i)), 0, 5));
                SeededBatch batch = new Seeder(Participant.connect(
                        TestData.configuration("standard-seed", other.baseUrl()), TestData.key(), TestData.LOCAL_TARGETS).management(),
                        new Cancellation()).seed(new RunSpec("1", ParkingBenchmark.DEFINITION, "run-1", Instant.EPOCH,
                                Preset.TRIAL, 1, 10_000,
                                Limits.PROPOSED, List.of(), JsonMappers.standard().createObjectNode()),
                                Workload.trial(5, 10, 5, 10, 10), LOGIN_UNTIL);
                assertThat(batch.spaces()).extracting(SeededSpace::number)
                        .containsExactlyInAnyOrderElementsOf(IntStream.rangeClosed(1, 80).boxed().toList());
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            a number twice    | {"spaceId":80,"number":80} | {"spaceId":80,"number":7}  | not allowed: 7. Missing: 80
            numbers from 0    | {"spaceId":80,"number":80} | {"spaceId":80,"number":0}  | not allowed: 0. Missing: 80
            a number above 80 | {"spaceId":80,"number":80} | {"spaceId":80,"number":81} | not allowed: 81. Missing: 80
            an ID twice       | {"spaceId":80,"number":80} | {"spaceId":7,"number":80}  | 80 spaces with 79 different IDs
            the same ID as number and text | {"spaceId":80,"number":80} | {"spaceId":"7","number":80} | 79 different IDs
            one space less    | ,{"spaceId":80,"number":80} | ''                        | 79 spaces
            """)
    @DisplayName("wrong spaces are refused")
    void wrongSpaces(String name, String original, String replacement, String message) {
        assertThat(normal()).contains(original);
        application.answer(200, answer("run-1-trial", "10", normal().replace(original, replacement), 0, 5));

        assertThatThrownBy(this::trial).hasMessageContaining(message);
    }

    @Test
    @DisplayName("an application without login is seeded without headers and without an expiry")
    void withoutLogin() {
        application.answer(200, answerWithoutLogin(5));

        SeededBatch batch = seed("no-login", Preset.TRIAL, Workload.trial(5, 10, 5, 10, 10));

        assertThat(batch.users()).hasSize(5).allSatisfy(user -> assertThat(user.headers()).isEmpty());
    }

    @Test
    @DisplayName("an application with login refuses a seed answer without login headers or expiry")
    void loginMissing() {
        application.answer(200, answerWithoutLogin(5));

        assertThatThrownBy(this::trial).hasMessageContaining("has no login header");
    }

    @Test
    @DisplayName("every seed page must have the same spaces")
    void laterPages() {
        answerRace("10", normal().replace("{\"spaceId\":1,\"number\":1}", "{\"spaceId\":1000,\"number\":1}"));

        assertThatThrownBy(() -> seed(Preset.RACE, Workload.race(1_000))).hasMessageContaining("differ between seed pages");
    }
}
