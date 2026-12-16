package com.kronos.benchmark.mock.config;

import com.kronos.benchmark.mock.model.Fault;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Settings of the mock. See application.yaml for their meaning. */
@Validated
@ConfigurationProperties("mock")
public record MockProperties(
        @NotBlank(message = "Set MOCK_MANAGEMENT_KEY") String managementKey,
        String managementHeader,
        @NotNull @Valid Paths paths,
        @NotNull String userTokenHeader,
        String userIdHeader,
        @Min(1) int spaces,
        @Min(1) long priceMinor,
        @NotBlank String currency,
        @NotNull LocalTime openingTime,
        @NotNull ZoneId zone,
        String ordinaryUserToken,
        @NotNull Duration responseDelay,
        Set<Fault> faults) {

    public record Paths(@NotBlank String seed, @NotBlank String audit, @NotBlank String cleanup) {
    }

    public MockProperties {
        userIdHeader = userIdHeader == null ? "" : userIdHeader;
        faults = faults == null ? Set.of() : Set.copyOf(faults);
    }

    /** Whether the business APIs need a login. Without one, the user is named by the header userIdHeader. */
    public boolean userLogin() {
        return userIdHeader.isEmpty();
    }

    /** Leaves out the key and the token. */
    @Override
    public String toString() {
        return "MockProperties[spaces=" + spaces + ", responseDelay=" + responseDelay + ", faults=" + faults + "]";
    }
}
