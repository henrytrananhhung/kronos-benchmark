package com.kronos.benchmark.core.storage;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.core.JacksonException;

/** Reads and writes JSON files. Readers see either the old or the new file, never half of it. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class JsonFiles {

    private static final String ENDING = ".json";

    public static void write(Path file, Object content) {
        write(file, bytes(content));
    }

    /** Writes JSON text exactly as it is. */
    public static void writeText(Path file, String json) {
        write(file, json.getBytes(StandardCharsets.UTF_8));
    }

    /** Writes a file that only its owner may read. */
    public static void writePrivate(Path file, Object content) {
        try {
            Files.createDirectories(file.getParent());
            // On Linux, createTempFile lets only the owner read the file, from its first moment on.
            Path temporary = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
            try {
                Files.write(temporary, bytes(content));
                replace(temporary, file);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            throw new KronosException("Cannot write " + file, e);
        }
    }

    private static void write(Path file, byte[] content) {
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(temporary, content);
            replace(temporary, file);
        } catch (IOException e) {
            throw new KronosException("Cannot write " + file, e);
        }
    }

    private static byte[] bytes(Object content) {
        return JsonMappers.standard().writerWithDefaultPrettyPrinter().writeValueAsBytes(content);
    }

    private static void replace(Path temporary, Path file) throws IOException {
        Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    public static <T> T read(Path file, Class<T> type) {
        try {
            return JsonMappers.standard().readValue(Files.readAllBytes(file), type);
        } catch (IOException | JacksonException e) {
            throw new KronosException("Cannot read " + file, e);
        }
    }

    /**
     * Reads a file that another process replaces and deletes at any time, so a missing one is normal. A file that is
     * there and cannot be read is an error, see {@link #findReadable}.
     */
    public static <T> Optional<T> find(Path file, Class<T> type) {
        try {
            return Files.isRegularFile(file) ? Optional.of(read(file, type)) : Optional.empty();
        } catch (KronosException e) {
            if (Files.exists(file)) {
                throw e;
            }
            return Optional.empty();
        }
    }

    /** Like {@link #find}, for a reader that asks again or can do without: what cannot be read is no answer yet. */
    public static <T> Optional<T> findReadable(Path file, Class<T> type) {
        try {
            return find(file, type);
        } catch (KronosException e) {
            return Optional.empty();
        }
    }

    /** The names of the JSON files in a directory without their ending, sorted. Empty without the directory. */
    public static List<String> names(Path directory) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(ENDING))
                    .map(name -> name.substring(0, name.length() - ENDING.length())).sorted().toList();
        } catch (IOException e) {
            throw new KronosException("Cannot read " + directory, e);
        }
    }

    /** Deletes a file. It may be gone already. */
    public static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new KronosException("Cannot delete " + file, e);
        }
    }
}
