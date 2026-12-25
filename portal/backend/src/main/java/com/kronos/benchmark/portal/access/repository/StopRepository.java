package com.kronos.benchmark.portal.access.repository;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.access.model.StopAnswer;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** The request to stop Kronos and its VM, and the VM's answer (decision 112). */
@Repository
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class StopRepository {

    private final DataLayout data;

    /** Leaves the request for the VM. An answer to an earlier one is forgotten first. */
    public void ask() {
        JsonFiles.delete(data.stopAnswer());
        JsonFiles.writeText(data.stopRequest(), "");
    }

    /** @return false when the VM has taken the request already */
    public boolean takeBack() {
        try {
            return Files.deleteIfExists(data.stopRequest());
        } catch (IOException e) {
            throw new KronosException("Cannot take back " + data.stopRequest(), e);
        }
    }

    public Optional<StopAnswer> answer() {
        return JsonFiles.findReadable(data.stopAnswer(), StopAnswer.class);
    }
}
