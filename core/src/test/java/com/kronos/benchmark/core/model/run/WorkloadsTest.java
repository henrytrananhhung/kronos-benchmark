package com.kronos.benchmark.core.model.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.InvalidOptionsException;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class WorkloadsTest {

    private static final Workload.Type RACE = Workload.Type.RACE;
    private static final Workload.Type SUSTAINED = Workload.Type.SUSTAINED;

    /** Options with only the named values; the rest stays at the default. */
    private static RunOptions options(Integer users, Integer rate, Integer seconds, Integer pre, Integer max,
            Workload.Type shape, Integer executions, OperationMix mix) {
        return new RunOptions(users, rate, seconds, pre, max, null, shape, executions, mix);
    }

    private static RunOptions vus(Integer pre, Integer max) {
        return options(null, null, null, pre, max, null, null, null);
    }

    private static OperationMix mix(int... shares) {
        return OperationMix.of(ParkingBenchmark.OPERATIONS, shares);
    }

    private static OperationCounts counts(int... counts) {
        return new OperationCounts(ParkingBenchmark.OPERATIONS.byId(counts));
    }

    private static RunOptions onlyMix(int... shares) {
        return options(null, null, null, null, null, null, null, mix(shares));
    }

    private static RunOptions custom(Integer users, Integer rate, Integer seconds, OperationMix mix) {
        return options(users, rate, seconds, null, null, SUSTAINED, null, mix);
    }

    private static void refused(Preset preset, RunOptions options, String message) {
        assertThatThrownBy(() -> Workloads.of(preset, options))
                .isInstanceOf(InvalidOptionsException.class)
                .hasMessageContaining(message);
    }

    @Nested
    @DisplayName("official race")
    class OfficialRace {

        @Test
        @DisplayName("has 1,000 distinct users with one virtual user and one reservation each, and expects 80 winners")
        void fixed() {
            List<Workload> workloads = Workloads.of(Preset.RACE, RunOptions.DEFAULTS);

            assertThat(workloads).singleElement().satisfies(race -> {
                assertThat(race.type()).isEqualTo(RACE);
                assertThat(race.users()).isEqualTo(1_000);
                assertThat(race.preAllocatedVUs()).isEqualTo(1_000);
                assertThat(race.maxVUs()).isEqualTo(1_000);
                assertThat(race.spaces()).isEqualTo(80);
                assertThat(race.scheduledOperations()).isEqualTo(1_000);
                assertThat(race.mix()).isEqualTo(ParkingBenchmark.RACE_MIX);
                assertThat(race.planned()).isEqualTo(counts(1_000, 0, 0));
            });
            assertThat(Preset.RACE.isOfficial()).isTrue();
        }

        @Test
        @DisplayName("accepts no load options, only the money of the test users")
        void nothingToChoose() {
            for (RunOptions options : List.of(options(10, null, null, null, null, null, null, null), vus(null, 2_000),
                    vus(1_000, null), options(null, null, null, null, null, null, 2, null), onlyMix(100, 0, 0),
                    options(null, null, null, null, null, RACE, null, null))) {
                refused(Preset.RACE, options, "official race is fixed");
            }
            assertThatCode(() -> Workloads.of(Preset.RACE,
                    new RunOptions(null, null, null, null, null, BigDecimal.TEN, null, null, null)))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("official sustained benchmark")
    class OfficialSustained {

        @Test
        @DisplayName("sends 1,500 per second for 180 s, by default once, with 1,500 to 4,000 virtual users and 70/20/10")
        void defaults() {
            List<Workload> workloads = Workloads.of(Preset.SUSTAINED, RunOptions.DEFAULTS);

            assertThat(workloads).singleElement().satisfies(execution -> {
                assertThat(execution.id()).isEqualTo("sustained-1");
                assertThat(execution.ratePerSecond()).isEqualTo(1_500);
                assertThat(execution.durationSeconds()).isEqualTo(180);
                assertThat(execution.scheduledOperations()).isEqualTo(270_000);
                assertThat(execution.users()).isEqualTo(5_000);
                assertThat(execution.preAllocatedVUs()).isEqualTo(1_500);
                assertThat(execution.maxVUs()).isEqualTo(4_000);
                assertThat(execution.mix()).isEqualTo(ParkingBenchmark.STANDARD_MIX);
                assertThat(execution.planned()).isEqualTo(counts(189_000, 54_000, 27_000));
                assertThat(execution.warmUpOperations()).isEqualTo(1_999);
            });
        }

        @Test
        @DisplayName("the recommended values are defaults, not requirements")
        void recommendedIsNotRequired() {
            assertThat(Workloads.of(Preset.SUSTAINED, vus(1_500, 1_500))).singleElement()
                    .satisfies(execution -> assertThat(execution.maxVUs()).isEqualTo(1_500));
            assertThat(Workloads.of(Preset.SUSTAINED, vus(2_000, null))).singleElement()
                    .satisfies(execution -> assertThat(execution.maxVUs()).isEqualTo(4_000));
            assertThat(Workloads.of(Preset.SUSTAINED, vus(null, 2_000))).singleElement()
                    .satisfies(execution -> assertThat(execution.preAllocatedVUs()).isEqualTo(1_500));
            assertThat(Workloads.of(Preset.SUSTAINED, vus(4_000, 4_000))).singleElement()
                    .satisfies(execution -> assertThat(execution.preAllocatedVUs()).isEqualTo(4_000));
            assertThat(Workloads.of(Preset.SUSTAINED, vus(5_000, null))).singleElement()
                    .satisfies(execution -> assertThat(execution.maxVUs()).isEqualTo(5_000));
            assertThat(Workloads.of(Preset.SUSTAINED, vus(5_000, 6_000))).singleElement()
                    .satisfies(execution -> assertThat(execution.preAllocatedVUs()).isEqualTo(5_000));
            assertThat(Workloads.of(Preset.SUSTAINED, options(null, null, null, null, null, null, 3, null)))
                    .extracting(Workload::id).containsExactly("sustained-1", "sustained-2", "sustained-3");
        }

        @ParameterizedTest
        @ValueSource(strings = {"70,20,10", "70,15,15", "75,15,10", "80,10,10", "90,5,5", "100,0,0"})
        @DisplayName("accepts every mix with at least 70% reservations")
        void mixes(String shares) {
            OperationMix mix = mix(Arrays.stream(shares.split(",")).mapToInt(Integer::parseInt).toArray());
            List<Workload> workloads = Workloads.of(Preset.SUSTAINED,
                    options(null, null, null, null, null, null, null, mix));

            assertThat(workloads.getFirst().mix()).isEqualTo(mix);
            assertThat(workloads.getFirst().planned().total()).isEqualTo(270_000);
        }

        @Test
        @DisplayName("refuses fewer than 70% reservations, wrong totals and fewer than 1,500 virtual users")
        void refusals() {
            refused(Preset.SUSTAINED, onlyMix(69, 21, 10), "at least 70% reservations");
            refused(Preset.SUSTAINED, onlyMix(70, 20, 9), "add up to 100%");
            refused(Preset.SUSTAINED, onlyMix(80, 30, -10), "from 0 to 100");
            refused(Preset.SUSTAINED, vus(1_499, null), "at least 1500 pre-allocated");
            refused(Preset.SUSTAINED, vus(null, 1_499), "at least 1500 virtual users");
            refused(Preset.SUSTAINED, vus(3_000, 2_000), "more pre-allocated virtual users than the largest");
            refused(Preset.SUSTAINED, options(null, null, null, null, null, null, 0, null), "at least 1");
            for (RunOptions load : List.of(options(5_000, null, null, null, null, null, null, null),
                    options(null, 1_000, null, null, null, null, null, null),
                    options(null, null, 60, null, null, null, null, null),
                    options(null, null, null, null, null, SUSTAINED, null, null))) {
                refused(Preset.SUSTAINED, load, "always sends 1500 operations per second");
                refused(Preset.FULL, load, "always sends 1500 operations per second");
            }
        }

        @Test
        @DisplayName("the full benchmark is the official race, then the chosen sustained executions")
        void full() {
            List<Workload> workloads = Workloads.of(Preset.FULL,
                    options(null, null, null, 2_000, 3_000, null, 2, mix(80, 10, 10)));

            assertThat(workloads).extracting(Workload::id).containsExactly("race", "sustained-1", "sustained-2");
            assertThat(workloads.getFirst().users()).isEqualTo(1_000);
            assertThat(workloads.subList(1, 3)).allSatisfy(execution -> {
                assertThat(execution.preAllocatedVUs()).isEqualTo(2_000);
                assertThat(execution.mix()).isEqualTo(mix(80, 10, 10));
            });
            assertThat(Workloads.of(Preset.FULL, RunOptions.DEFAULTS)).hasSize(2).last().satisfies(execution -> {
                assertThat(execution.preAllocatedVUs()).isEqualTo(1_500);
                assertThat(execution.maxVUs()).isEqualTo(4_000);
            });
        }
    }

    @Nested
    @DisplayName("integration trial")
    class Trial {

        @Test
        @DisplayName("is fixed: 50 users, 20 per second for 15 s, 70/20/10, and never official")
        void fixed() {
            assertThat(Workloads.of(Preset.TRIAL, RunOptions.DEFAULTS)).singleElement().satisfies(trial -> {
                assertThat(trial.id()).isEqualTo("trial");
                assertThat(trial.users()).isEqualTo(50);
                assertThat(trial.scheduledOperations()).isEqualTo(300);
                assertThat(trial.preAllocatedVUs()).isEqualTo(20);
                assertThat(trial.maxVUs()).isEqualTo(40);
                assertThat(trial.mix()).isEqualTo(ParkingBenchmark.STANDARD_MIX);
            });
            assertThat(Preset.TRIAL.category()).isEqualTo(Preset.Category.TRIAL);
            for (RunOptions options : List.of(options(5, null, null, null, null, null, null, null),
                    options(null, 5, null, null, null, null, null, null), vus(5, null), vus(null, 5),
                    onlyMix(100, 0, 0), options(null, null, null, null, null, SUSTAINED, null, null))) {
                refused(Preset.TRIAL, options, "integration trial is fixed");
            }
        }
    }

    @Nested
    @DisplayName("custom benchmark")
    class Custom {

        @ParameterizedTest
        @ValueSource(ints = {30, 80, 100, 200, 500, 1_000})
        @DisplayName("a race has the chosen number of users, each with one virtual user and one reservation")
        void race(int users) {
            List<Workload> workloads =
                    Workloads.of(Preset.CUSTOM, options(users, null, null, null, null, RACE, null, null));

            assertThat(workloads).singleElement().satisfies(race -> {
                assertThat(race.isRace()).isTrue();
                assertThat(race.users()).isEqualTo(users);
                assertThat(race.preAllocatedVUs()).isEqualTo(users);
                assertThat(race.maxVUs()).isEqualTo(users);
                assertThat(race.planned()).isEqualTo(counts(users, 0, 0));
            });
        }

        @Test
        @DisplayName("a race accepts nothing but its users")
        void raceOptions() {
            refused(Preset.CUSTOM, options(100, 10, null, null, null, RACE, null, null), "only a number of users");
            refused(Preset.CUSTOM, options(100, null, null, null, 200, RACE, null, null), "only a number of users");
            refused(Preset.CUSTOM, options(100, null, null, null, null, RACE, null, ParkingBenchmark.STANDARD_MIX),
                    "only a number of users");
            refused(Preset.CUSTOM, options(100, null, null, null, null, null, null, null), "needs a shape");
        }

        @Test
        @DisplayName("a constant load takes rate, duration, users, virtual users, executions and any mix")
        void sustained() {
            Workload fast = Workloads.of(Preset.CUSTOM, custom(200, 500, 60, null)).getFirst();
            assertThat(fast.scheduledOperations()).isEqualTo(30_000);
            assertThat(fast.users()).isEqualTo(200);
            assertThat(fast.maxVUs()).isEqualTo(1_000);
            assertThat(fast.warmUpOperations()).isEqualTo(1_999);

            assertThat(Workloads.of(Preset.CUSTOM, custom(null, 1_500, 30, null)).getFirst().scheduledOperations())
                    .isEqualTo(45_000);
            Workload tuned = Workloads.of(Preset.CUSTOM,
                    options(null, 100, 10, 50, 300, SUSTAINED, 3, mix(50, 30, 20))).getLast();
            assertThat(tuned.id()).isEqualTo("sustained-3");
            assertThat(tuned.preAllocatedVUs()).isEqualTo(50);
            assertThat(tuned.maxVUs()).isEqualTo(300);
            assertThat(tuned.planned()).isEqualTo(counts(500, 300, 200));

            Workload small = Workloads.of(Preset.CUSTOM, custom(null, null, null, null)).getFirst();
            assertThat(small.scheduledOperations()).isEqualTo(300);
            assertThat(small.mix()).isEqualTo(ParkingBenchmark.STANDARD_MIX);
        }

        @ParameterizedTest
        @ValueSource(strings = {"100,0,0", "0,100,0", "0,0,100", "50,30,20", "33,33,34", "1,0,99"})
        @DisplayName("allows any mix with a total of 100, also single operations and less than 70% reservations")
        void mixes(String shares) {
            OperationMix mix = mix(Arrays.stream(shares.split(",")).mapToInt(Integer::parseInt).toArray());
            Workload workload = Workloads.of(Preset.CUSTOM, custom(null, 7, 13, mix)).getFirst();

            assertThat(workload.scheduledOperations()).isEqualTo(91);
            assertThat(workload.planned().total()).isEqualTo(91);
            assertThat(workload.mix()).isEqualTo(mix);
        }

        @Test
        @DisplayName("stays within the limits of the runner")
        void limits() {
            refused(Preset.CUSTOM, custom(5_001, null, null, null), "at most 5000 test users");
            refused(Preset.CUSTOM, options(5_001, null, null, null, null, RACE, null, null), "at most 5000 test users");
            refused(Preset.CUSTOM, custom(null, 1_501, 10, null), "at most 1500 operations per second");
            refused(Preset.CUSTOM, custom(null, 1_500, 181, null), "at most 270000 operations per execution");
            refused(Preset.CUSTOM, custom(null, 10, 601, null), "at most 600 seconds");
            refused(Preset.CUSTOM, options(null, null, null, null, 10_001, SUSTAINED, null, null),
                    "at most 10000 virtual users");
            refused(Preset.CUSTOM, options(null, null, null, null, null, SUSTAINED, 6, null), "at most 5 executions");
            refused(Preset.CUSTOM, options(null, null, null, 20, 10, SUSTAINED, null, null), "more pre-allocated");
            refused(Preset.CUSTOM, custom(0, null, null, null), "at least 1");
        }

        @Test
        @DisplayName("is never official, also with exactly the official settings")
        void neverOfficial() {
            List<Workload> same = Workloads.of(Preset.CUSTOM,
                    options(5_000, 1_500, 180, 1_500, 4_000, SUSTAINED, 1, ParkingBenchmark.STANDARD_MIX));

            assertThat(same).isEqualTo(Workloads.of(Preset.SUSTAINED, RunOptions.DEFAULTS));
            assertThat(Preset.CUSTOM.isOfficial()).isFalse();
            assertThat(Preset.CUSTOM.category()).isEqualTo(Preset.Category.CUSTOM);
        }
    }

    @Test
    @DisplayName("a workload of a file written before Phase 4.2 keeps its meaning: 70/20/10, or reservations only")
    void history() {
        JsonMapper json = JsonMapper.builder().build();
        Workload sustained = json.readValue("""
                {"id":"sustained-1","type":"SUSTAINED","users":5000,"spaces":80,"ratePerSecond":1500,
                 "durationSeconds":180,"warmUpSeconds":20,"warmUpRatePerSecond":100,"preAllocatedVUs":4000,
                 "maxVUs":4000}""", Workload.class);
        Workload race = json.readValue("""
                {"id":"race","type":"RACE","users":1000,"spaces":80,"warmUpSeconds":20,"preAllocatedVUs":1000,
                 "maxVUs":1000}""", Workload.class);

        assertThat(sustained).isEqualTo(Workloads.of(Preset.SUSTAINED, vus(4_000, 4_000)).getFirst());
        assertThat(race).isEqualTo(Workload.race(1_000));
        assertThat(json.writeValueAsString(Workload.race(30))).contains("\"mix\":{\"reserve\":100,\"spaces\":0,\"deposit\":0}");
    }
}
