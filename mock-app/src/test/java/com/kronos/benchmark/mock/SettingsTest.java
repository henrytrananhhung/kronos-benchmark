package com.kronos.benchmark.mock;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.mock.common.config.MockProperties;
import com.kronos.benchmark.mock.parking.config.ParkingProperties;
import com.kronos.benchmark.mock.parking.model.Fault;
import com.kronos.benchmark.mock.parking.model.Processing;
import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.source.ConfigurationPropertyName;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.boot.test.util.TestPropertyValues.Type;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.io.ClassPathResource;

/** All settings begin with "mock", but two records read them: what every specification has, and what parking adds. */
class SettingsTest {

    @EnableConfigurationProperties({MockProperties.class, ParkingProperties.class})
    static class Settings {
    }

    private static ApplicationContextRunner application(String... variables) {
        return new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withInitializer(context ->
                        TestPropertyValues.of(variables).applyTo(context.getEnvironment(), Type.SYSTEM_ENVIRONMENT))
                .withUserConfiguration(Settings.class);
    }

    private static List<String> names(Class<? extends Record> settings) {
        return Arrays.stream(settings.getRecordComponents())
                .map(component -> component.getName().replaceAll("([A-Z])", "-$1").toLowerCase(Locale.ROOT))
                .toList();
    }

    @Test
    @DisplayName("every setting of application.yaml is read by exactly one of the two records")
    void oneOwner() throws IOException {
        EnumerablePropertySource<?> file = (EnumerablePropertySource<?>) new YamlPropertySourceLoader()
                .load("application", new ClassPathResource("application.yaml")).getFirst();
        Set<String> written = Arrays.stream(file.getPropertyNames())
                .map(ConfigurationPropertyName::of)
                .filter(ConfigurationPropertyName.of("mock")::isAncestorOf)
                .map(name -> name.getElement(1, ConfigurationPropertyName.Form.DASHED))
                .collect(Collectors.toSet());
        assertThat(Stream.concat(names(MockProperties.class).stream(), names(ParkingProperties.class).stream()))
                .doesNotHaveDuplicates()
                .containsExactlyInAnyOrderElementsOf(written);
    }

    @Test
    @DisplayName("the variables of the containers reach both records")
    void variables() {
        application("MOCK_MANAGEMENT_KEY=key-1", "MOCK_RESPONSE_DELAY=20ms", "MOCK_CLOCK_OFFSET=-60s", "MOCK_SPACES=3",
                "MOCK_PROCESSING=HYBRID", "MOCK_PROCESSING_PER_SECOND=32", "MOCK_FAULTS=DOUBLE_BOOKING,LOST_DEPOSIT",
                "MOCK_ORDINARY_USER_TOKEN=token-1").run(context -> {
                    MockProperties common = context.getBean(MockProperties.class);
                    assertThat(common.managementKey()).isEqualTo("key-1");
                    assertThat(common.responseDelay()).isEqualTo(Duration.ofMillis(20));
                    assertThat(common.clockOffset()).isEqualTo(Duration.ofSeconds(-60));
                    assertThat(common.paths()).isEqualTo(new MockProperties.Paths("/api/seed", "/api/audit", "/api/cleanup"));
                    ParkingProperties parking = context.getBean(ParkingProperties.class);
                    assertThat(parking.spaces()).isEqualTo(3);
                    assertThat(parking.priceMinor()).isEqualTo(1000);
                    assertThat(parking.processing()).isEqualTo(Processing.HYBRID);
                    assertThat(parking.processingPerSecond()).isEqualTo(32);
                    assertThat(parking.faults()).containsExactlyInAnyOrder(Fault.DOUBLE_BOOKING, Fault.LOST_DEPOSIT);
                    assertThat(common + " " + parking).doesNotContain("key-1").doesNotContain("token-1");
                });
    }

    @Test
    @DisplayName("without a key the application does not start, unless it was opened on purpose")
    void missingKey() {
        application().run(context -> assertThat(context).getFailure().rootCause()
                .hasMessageContaining("Set MOCK_MANAGEMENT_KEY"));
        application("MOCK_MANAGEMENT_OPEN=true").run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    @DisplayName("a setting of parking that is not possible stops the start")
    void impossibleParking() {
        application("MOCK_MANAGEMENT_KEY=key-1", "MOCK_SPACES=0")
                .run(context -> assertThat(context).getFailure().rootCause().hasMessageContaining("spaces"));
    }
}
