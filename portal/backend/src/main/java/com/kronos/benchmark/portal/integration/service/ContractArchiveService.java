package com.kronos.benchmark.portal.integration.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Service;

/** The published contract as one ZIP, in its own folders, so that the references between the files work. */
@Service
public class ContractArchiveService {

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

    public byte[] zip() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (String file : FILES) {
                zip.putNextEntry(new ZipEntry(file));
                try (InputStream content = ContractArchiveService.class.getResourceAsStream("/kronos/" + file)) {
                    content.transferTo(zip);
                }
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }
}
