package com.kronos.benchmark.core.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.KronosException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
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

    @Test
    @DisplayName("a missing file is normal; one that is there but cannot be read is an error, or no answer yet")
    void optionalReads() {
        Path good = directory.resolve("good.json");
        Path half = directory.resolve("half.json");
        JsonFiles.write(good, Map.of("a", 1));
        JsonFiles.writeText(half, "{ \"a\" : ");

        assertThat(JsonFiles.find(good, JsonNode.class).orElseThrow().path("a").asInt()).isEqualTo(1);
        assertThat(JsonFiles.findReadable(good, JsonNode.class).orElseThrow().path("a").asInt()).isEqualTo(1);
        for (Path missing : List.of(directory.resolve("missing.json"), directory)) {
            assertThat(JsonFiles.find(missing, JsonNode.class)).isEmpty();
            assertThat(JsonFiles.findReadable(missing, JsonNode.class)).isEmpty();
        }
        assertThatThrownBy(() -> JsonFiles.find(half, JsonNode.class))
                .isInstanceOf(KronosException.class).hasMessage("Cannot read " + half);
        assertThat(JsonFiles.findReadable(half, JsonNode.class)).isEmpty();
    }

    @Test
    @DisplayName("the names of JSON files come sorted and without their ending, other files are left out")
    void names() {
        for (String name : List.of("b.json", "a.json", "a.json.tmp", "c.cancel")) {
            JsonFiles.writeText(directory.resolve(name), "{}");
        }

        assertThat(JsonFiles.names(directory)).containsExactly("a", "b");
        assertThat(JsonFiles.names(directory.resolve("missing"))).isEmpty();
    }

    private record Line(int number, String text) {
    }

    @Test
    @DisplayName("lines are added at the end, in their order, and nothing that was written before changes")
    void appendLine() throws Exception {
        Path file = directory.resolve("new/audit.jsonl");

        JsonFiles.appendLine(file, new Line(1, "two\nlines"));
        String before = Files.readString(file);
        JsonFiles.appendLine(file, new Line(2, "é"));

        assertThat(Files.readString(file)).isEqualTo(before + "{\"number\":2,\"text\":\"é\"}\n");
        assertThat(before).isEqualTo("{\"number\":1,\"text\":\"two\\nlines\"}\n");
        assertThat(JsonFiles.readLines(file, Line.class)).containsExactly(new Line(1, "two\nlines"), new Line(2, "é"));
    }

    @Test
    @DisplayName("a line that cannot be read is left out, and the others stay")
    void unreadableLines() {
        Path file = directory.resolve("audit.jsonl");
        JsonFiles.writeText(file, "{\"number\":1}\n\nnull\n{\"number\":\nno JSON\n{\"number\":2}\n{\"num");

        assertThat(JsonFiles.readLines(file, Line.class)).containsExactly(new Line(1, null), new Line(2, null));
        assertThat(JsonFiles.readLines(directory.resolve("missing.jsonl"), Line.class)).isEmpty();
    }

    @Test
    @DisplayName("a line that cannot be written is an error")
    void unwritableLine() {
        assertThatThrownBy(() -> JsonFiles.appendLine(directory, new Line(1, "a")))
                .isInstanceOf(KronosException.class).hasMessage("Cannot write " + directory);
    }

    @Test
    @DisplayName("deleting a missing file is fine, a file that cannot be deleted is an error")
    void delete() {
        Path file = directory.resolve("folder/a.json");
        JsonFiles.write(file, Map.of());

        assertThatThrownBy(() -> JsonFiles.delete(file.getParent()))
                .isInstanceOf(KronosException.class).hasMessage("Cannot delete " + file.getParent());
        JsonFiles.delete(file);
        JsonFiles.delete(file);

        assertThat(file).doesNotExist();
    }
}
