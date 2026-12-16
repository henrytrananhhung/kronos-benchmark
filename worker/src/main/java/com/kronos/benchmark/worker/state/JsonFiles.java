package com.kronos.benchmark.worker.state;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import tools.jackson.core.JacksonException;

/** Reads and writes JSON files. Readers see either the old or the new file, never half of it. */
public final class JsonFiles {

    private JsonFiles() {
    }

    public static void write(Path file, Object content) {
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(temporary, JsonMappers.standard().writerWithDefaultPrettyPrinter().writeValueAsBytes(content));
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new KronosException("Cannot write " + file, e);
        }
    }

    public static <T> T read(Path file, Class<T> type) {
        try {
            return JsonMappers.standard().readValue(Files.readAllBytes(file), type);
        } catch (IOException | JacksonException e) {
            throw new KronosException("Cannot read " + file, e);
        }
    }
}
