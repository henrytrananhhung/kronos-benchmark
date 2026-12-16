package com.kronos.benchmark.core;

import com.kronos.benchmark.core.mapper.ConfigurationReader;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/** Access to the published example configurations. */
public final class Examples {

    private Examples() {
    }

    public static String text(String name) {
        try (InputStream stream = Examples.class.getResourceAsStream("/kronos/examples/" + name + ".json")) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static ParticipantConfiguration configuration(String name) {
        return new ConfigurationReader().read(text(name)).configuration();
    }
}
