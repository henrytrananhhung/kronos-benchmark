package com.kronos.benchmark.core.storage;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

class JsonFilesTest {

    @TempDir
    private Path directory;

    @Test
    @DisplayName("text is stored exactly as it was written")
    void text() throws Exception {
        Path file = directory.resolve("new/a.json");

        JsonFiles.writeText(file, "{ \"a\" : 12345678901234567890.10 }\n");
        JsonFiles.writeText(file, "{ \"b\" : 1.10 }");

        assertThat(Files.readString(file)).isEqualTo("{ \"b\" : 1.10 }");
    }

    @Test
    @DisplayName("a private file replaces the old one and leaves no copy behind")
    void privateFile() throws Exception {
        Path file = directory.resolve("key.json");

        JsonFiles.writePrivate(file, Map.of("key", "one"));
        JsonFiles.writePrivate(file, Map.of("key", "two"));

        assertThat(JsonFiles.read(file, JsonNode.class).path("key").asString()).isEqualTo("two");
        try (Stream<Path> files = Files.list(directory)) {
            assertThat(files).containsExactly(file);
        }
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "Windows has no such permissions. The containers run on Linux")
    @DisplayName("only the owner may read a private file")
    void permissions() throws Exception {
        Path file = directory.resolve("key.json");

        JsonFiles.writePrivate(file, Map.of("key", "one"));

        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(file))).isEqualTo("rw-------");
    }
}
