package com.kronos.benchmark.portal.common.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.portal.common.model.AuditEntry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AuditRepositoryTest {

    private static final YearMonth DECEMBER = YearMonth.of(2026, 12);

    @TempDir
    private Path directory;
    private DataLayout data;
    private AuditRepository audit;

    @BeforeEach
    void open() {
        data = new DataLayout(directory);
        audit = new AuditRepository(data);
    }

    private static AuditEntry entry(String at, String actor, int number, String detail) {
        return new AuditEntry(Instant.parse(at), actor, "TEST", "app-1", String.valueOf(number), detail);
    }

    @Test
    @DisplayName("people who change something at the same time get whole lines, each in its own order")
    void sameTime() throws Exception {
        int people = 8;
        int changes = 40;
        // Longer than one write of Java, so that lines would mix if two were written at the same time.
        String detail = "x".repeat(30_000);
        try (ExecutorService threads = Executors.newFixedThreadPool(people)) {
            for (int person = 0; person < people; person++) {
                String actor = "person-" + person;
                threads.submit(() -> IntStream.range(0, changes)
                        .forEach(number -> audit.append(entry("2026-12-24T10:00:00Z", actor, number, detail))));
            }
        }

        List<AuditEntry> entries = audit.read(DECEMBER);
        assertThat(entries).hasSize(people * changes).allSatisfy(item -> assertThat(item.detail()).isEqualTo(detail));
        for (int person = 0; person < people; person++) {
            String actor = "person-" + person;
            assertThat(entries.stream().filter(item -> item.actor().equals(actor)).map(AuditEntry::subject))
                    .containsExactlyElementsOf(IntStream.range(0, changes).mapToObj(String::valueOf).toList());
        }
        assertThat(Files.readAllLines(data.portalAudit(DECEMBER))).hasSize(people * changes);
    }

    @Test
    @DisplayName("every month in UTC has a file of its own")
    void months() {
        audit.append(entry("2026-12-31T23:59:59Z", "a", 1, null));
        audit.append(entry("2027-01-01T00:00:00Z", "a", 2, null));

        assertThat(audit.read(DECEMBER)).extracting(AuditEntry::subject).containsExactly("1");
        assertThat(audit.read(YearMonth.of(2027, 1))).extracting(AuditEntry::subject).containsExactly("2");
        assertThat(audit.read(YearMonth.of(2027, 2))).isEmpty();
    }
}
