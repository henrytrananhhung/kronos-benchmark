package com.kronos.benchmark.portal.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.model.access.AccessAuditEntry;
import com.kronos.benchmark.core.model.access.ParticipantSnapshot;
import com.kronos.benchmark.portal.dto.response.AdminAccessResponse;
import com.kronos.benchmark.portal.dto.response.AuditLine;
import com.kronos.benchmark.portal.model.AuditEntry;
import com.kronos.benchmark.portal.repository.ParticipantDirectory.Freshness;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class AdminMapperTest {

    private static final Instant NOW = Instant.parse("2026-12-23T10:00:00Z");

    private final AdminMapper mapper = Mappers.getMapper(AdminMapper.class);

    @Test
    @DisplayName("audit lines say whether the portal or the monitor wrote them")
    void lines() {
        assertThat(mapper.toPortalLines(List.of(new AuditEntry(NOW, "actor", "ACTION", "app", "subject", "detail"))))
                .containsExactly(new AuditLine(NOW, "PORTAL", "actor", "ACTION", "app", "subject", "detail"));
        assertThat(mapper.toMonitorLines(List.of(new AccessAuditEntry(NOW, "actor", "ACTION", "subject", "detail"))))
                .containsExactly(new AuditLine(NOW, "MONITOR", "actor", "ACTION", null, "subject", "detail"));
    }

    @Test
    @DisplayName("the policy shows what the monitor read, without the etag")
    void policy() {
        ParticipantSnapshot snapshot = new ParticipantSnapshot(NOW, "etag", true, List.of("example.org"),
                List.of("person@example.org"), List.of("group:all@example.org"), List.of("roles/other"),
                NOW.minusSeconds(60));

        assertThat(mapper.toPolicy(snapshot, Freshness.FRESH, NOW.plusSeconds(5))).isEqualTo(
                new AdminAccessResponse.Policy(NOW, Freshness.FRESH, NOW.plusSeconds(5), true, List.of("example.org"),
                        List.of("group:all@example.org"), List.of("roles/other"), NOW.minusSeconds(60)));
    }
}
