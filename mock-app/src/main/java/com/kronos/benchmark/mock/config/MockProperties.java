package com.kronos.benchmark.mock.config;

import com.kronos.benchmark.mock.model.Fault;
import com.kronos.benchmark.mock.model.Processing;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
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
        String managementKey,
        boolean managementOpen,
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
        Processing processing,
        Duration processingDelay,
        @Min(0) int processingPerSecond,
        Duration clockOffset,
        Set<Fault> faults) {

    public record Paths(@NotBlank String seed, @NotBlank String audit, @NotBlank String cleanup) {
    }

    public MockProperties {
        userIdHeader = userIdHeader == null ? "" : userIdHeader;
        processing = processing == null ? Processing.SYNCHRONOUS : processing;
        processingDelay = processingDelay == null ? Duration.ZERO : processingDelay;
        clockOffset = clockOffset == null ? Duration.ZERO : clockOffset;
        faults = faults == null ? Set.of() : Set.copyOf(faults);
    }

    /** An open mock has to be chosen. Without that choice, a missing key stops the start. */
    @AssertTrue(message = "Set MOCK_MANAGEMENT_KEY")
    public boolean isManagementProtected() {
        return managementOpen || managementKey != null && !managementKey.isBlank();
    }

    /** Whether the business APIs need a login. Without one, the user is named by the header userIdHeader. */
    public boolean userLogin() {
        return userIdHeader.isEmpty();
    }

    /** Leaves out the key and the token. */
    @Override
    public String toString() {
        return "MockProperties[spaces=" + spaces + ", responseDelay=" + responseDelay + ", processing=" + processing + ", faults=" + faults + "]";
    }
}
