package com.kronos.benchmark.portal.service.integration;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Service;

/**
 * What participants may download, as one ZIP: the published contract alone, or with the guides. The files are the
 * ones of this version, packed at build time, in the folders of the repository, so that the links between them work.
 */
@Service
public class ContractArchiveService {

    /** The guides for participants, from docs/. Nothing else of docs/ is in the program. */
    private static final List<String> GUIDES = List.of("docs/integration-guide.md", "docs/workloads.md");
    private static final String INTRODUCTION = "/documentation/README.md";
    /** From the frontend, whose guide shows the same texts. */
    private static final String TROUBLESHOOTING = "/documentation/troubleshooting.json";
    private static final List<String> FILES = List.of(
            "README.md",
            "openapi/management-api.yaml",
            "schemas/management-api.schema.json",
            "schemas/participant-configuration.schema.json",
            "examples/standard-seed.json",
            "examples/custom-seed.json",
            "examples/custom-api.json",
            "examples/no-login.json",
            "examples/no-authentication.json",
            "examples/asynchronous.json",
            "examples/mock-async.json",
            "examples/mock-hybrid.json",
            "examples/seed-responses/standard.json",
            "examples/seed-responses/no-login.json",
            "examples/seed-responses/custom.json",
            "examples/seed-responses/complete-standard.json",
            "examples/seed-responses/complete-no-login.json",
            "examples/seed-responses/complete-custom.json",
            "examples/management-answers/audit-status.json",
            "examples/management-answers/audit-status-after-cleanup.json",
            "examples/management-answers/audit-reservations.json",
            "examples/management-answers/audit-charges.json",
            "examples/management-answers/audit-accounts.json",
            "examples/management-answers/audit-operations.json",
            "examples/management-answers/audit-operations-asynchronous.json",
            "examples/management-answers/cleanup.json",
            "examples/management-answers/cleanup-in-progress.json");

    /** The contract alone. The plugin compares its schemas with the ones in it. */
    public byte[] contract() {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        FILES.forEach(file -> entries.put(file, read("/kronos/" + file)));
        return zip(entries);
    }

    /** Everything that a team or its coding agent needs without the portal. */
    public byte[] documentation() {
        String introduction = new String(read(INTRODUCTION), StandardCharsets.UTF_8)
                .replace("{{benchmarkDefinition}}", ParkingBenchmark.DEFINITION.version());
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("README.md", introduction.getBytes(StandardCharsets.UTF_8));
        GUIDES.forEach(file -> entries.put(file, read("/kronos/" + file)));
        entries.put("docs/troubleshooting.md",
                TroubleshootingGuide.markdown(JsonMappers.standard().readTree(read(TROUBLESHOOTING)))
                        .getBytes(StandardCharsets.UTF_8));
        FILES.forEach(file -> entries.put("contract/" + file, read("/kronos/" + file)));
        return zip(entries);
    }

    private static byte[] zip(Map<String, byte[]> entries) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private static byte[] read(String resource) {
        try (InputStream content = ContractArchiveService.class.getResourceAsStream(resource)) {
            return content.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
