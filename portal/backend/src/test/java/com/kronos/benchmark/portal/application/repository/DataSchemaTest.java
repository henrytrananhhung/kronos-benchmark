package com.kronos.benchmark.portal.application.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.application.model.ApplicationOwner;
import com.kronos.benchmark.portal.application.model.ApplicationRole;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DataSchemaTest {

    @TempDir
    private Path directory;

    private DataLayout data() {
        return new DataLayout(directory);
    }

    @Test
    @DisplayName("older data is marked as version 2, and its sharing files become runner grants without sharedWith")
    void migratesOlderData() throws IOException {
        DataLayout data = data();
        Files.createDirectories(data.applicationOwners());
        Files.writeString(data.applicationOwner("parking-anna"), """
                {"owner":"anna@example.com","createdAt":"2026-12-20T10:00:00Z",
                 "sharedWith":[{"email":"ben@example.com","grantedAt":"2026-12-20T11:00:00Z"}]}""");
        Files.writeString(data.applicationOwner("parking-carl"), """
                {"owner":"carl@example.com","createdAt":"2026-12-20T10:00:00Z"}""");

        new DataSchema(data);

        assertThat(DataSchema.version(data)).isEqualTo(2);
        String rewritten = Files.readString(data.applicationOwner("parking-anna"));
        assertThat(rewritten).doesNotContain("sharedWith").contains("\"grants\"");
        ApplicationOwner owner = JsonFiles.read(data.applicationOwner("parking-anna"), ApplicationOwner.class);
        assertThat(owner.roleOf("ben@example.com")).contains(ApplicationRole.RUNNER);
        assertThat(owner.roleOf("carl@example.com")).isEmpty();
        assertThat(Files.readString(data.applicationOwner("parking-carl"))).as("files without sharing stay")
                .doesNotContain("grants\":[{");
    }

    @Test
    @DisplayName("a portal refuses to start on data of a newer version, and leaves it untouched")
    void refusesNewerData() throws IOException {
        DataLayout data = data();
        JsonFiles.write(data.dataSchema(), Map.of("version", 3));
        String before = Files.readString(data.dataSchema());

        assertThatThrownBy(() -> new DataSchema(data)).isInstanceOf(KronosException.class)
                .hasMessageContaining("newer Kronos").hasMessageContaining("version 3");
        assertThat(Files.readString(data.dataSchema())).isEqualTo(before);
    }

    @Test
    @DisplayName("an unreadable version is refused instead of being taken as old data")
    void refusesUnreadableVersion() throws IOException {
        DataLayout data = data();
        Files.createDirectories(data.owners());
        Files.writeString(data.dataSchema(), "{\"version\":\"two\"}");

        assertThatThrownBy(() -> new DataSchema(data)).isInstanceOf(KronosException.class)
                .hasMessageContaining("Cannot read the data version");
    }

    @Test
    @DisplayName("data of the same version is neither migrated nor written again")
    void sameVersion() throws IOException {
        DataLayout data = data();
        JsonFiles.write(data.dataSchema(), Map.of("version", 2));
        Files.createDirectories(data.applicationOwners());
        String legacy = "{\"owner\":\"anna@example.com\",\"sharedWith\":[]}";
        Files.writeString(data.applicationOwner("parking-anna"), legacy);

        new DataSchema(data);

        assertThat(Files.readString(data.applicationOwner("parking-anna"))).isEqualTo(legacy);
    }

    @Test
    @DisplayName("deploy.sh records the same data version, which kronosctl rollback compares with the data")
    void deploymentKnowsTheVersion() throws IOException {
        assertThat(Files.readString(Path.of("../../infra/gcp/deploy/deploy.sh")))
                .contains("\nDATA_SCHEMA=" + DataSchema.VERSION + "\n", "KRONOS_DATA_SCHEMA=$DATA_SCHEMA");
    }
}
