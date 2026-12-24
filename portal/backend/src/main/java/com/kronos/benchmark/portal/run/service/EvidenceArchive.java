package com.kronos.benchmark.portal.run.service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Packs all files of one run. It writes directly to the browser, because the records of a full run are large. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class EvidenceArchive {

    /** @param infrastructure what the monitor has collected, kept apart from the folder of the run */
    public static void write(Path folder, Optional<Path> infrastructure, OutputStream output) throws IOException {
        List<Path> files;
        try (Stream<Path> paths = Files.walk(folder)) {
            files = paths.filter(Files::isRegularFile).sorted().toList();
        }
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            for (Path file : files) {
                add(zip, folder.relativize(file).toString().replace('\\', '/'), file);
            }
            if (infrastructure.isPresent()) {
                add(zip, "infrastructure.json", infrastructure.get());
            }
        }
    }

    private static void add(ZipOutputStream zip, String name, Path file) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        Files.copy(file, zip);
        zip.closeEntry();
    }
}
