package com.kronos.benchmark.worker;

import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.evidence.AuditOperation;
import com.kronos.benchmark.core.model.evidence.AuditStatus;
import com.kronos.benchmark.core.model.seed.Booking;
import com.kronos.benchmark.core.model.seed.SeededSpace;
import com.kronos.benchmark.core.model.seed.SeededUser;
import com.kronos.benchmark.core.validator.TargetPolicy;
import com.kronos.benchmark.worker.config.KeySource;
import com.kronos.benchmark.worker.config.ManagementKey;
import com.kronos.benchmark.worker.model.AuditFacts;
import com.kronos.benchmark.worker.model.SeededBatch;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import tools.jackson.databind.node.JsonNodeFactory;

/** Data that several tests need. */
public final class TestData {

    public static final String KEY = "secret-management-key";
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private TestData() {
    }

    /** One of the published example configurations, with another address. */
    public static ParticipantConfiguration configuration(String example, String baseUrl) {
        return new ConfigurationReader()
                .read(text(example).replaceFirst("http://mock[a-z-]*:8080", baseUrl)).configuration();
    }

    public static ParticipantConfiguration configuration(String example) {
        return configuration(example, "http://mock:8080");
    }

    /** The test applications run on this computer. */
    public static final TargetPolicy LOCAL_TARGETS = new TargetPolicy(true);

    public static KeySource key() {
        return application -> ManagementKey.load(null, Map.of("KRONOS_MANAGEMENT_KEY", KEY));
    }

    /** Fails the test when anyone asks for a key. */
    public static KeySource noKey() {
        return application -> {
            throw new AssertionError("A key was asked for, although none is needed");
        };
    }

    public static SeededBatch batch(int users, int spaces) {
        return new SeededBatch(new Booking(true, LocalDate.of(2026, 12, 17), 1_000),
                IntStream.rangeClosed(1, spaces)
                        .mapToObj(i -> new SeededSpace(JSON.numberNode(i), i, JSON.objectNode())).toList(),
                IntStream.rangeClosed(1, users)
                        .mapToObj(i -> new SeededUser("u" + i, Map.of("Authorization", "Bearer token-of-" + i),
                                JSON.objectNode().put("vehicleId", 9_000_000_000_000_000_000L + i), 10_000))
                        .toList());
    }

    /** An audit of an application whose clock is ahead, with these background operations and nothing else. */
    public static AuditFacts facts(AuditStatus status, Duration clockDifference, List<AuditOperation> operations) {
        return new AuditFacts(status, clockDifference, Duration.ZERO, Duration.ZERO, List.of(), List.of(), List.of(),
                operations);
    }

    public static String text(String example) {
        try (InputStream stream = TestData.class.getResourceAsStream("/kronos/examples/" + example + ".json")) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
