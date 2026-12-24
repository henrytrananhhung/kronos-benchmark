package com.kronos.benchmark.portal.application.repository;

import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.application.model.TargetApproval;
import java.nio.file.Files;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** The destinations that administrators have approved, in one file. */
@Repository
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class TargetApprovalRepository {

    private final DataLayout data;

    public synchronized Optional<TargetApproval> find(String owner, String origin) {
        return findAll().stream().filter(approval -> isFor(approval, owner, origin)).findFirst();
    }

    public synchronized void save(TargetApproval approval) {
        write(Stream.concat(
                findAll().stream().filter(other -> !isFor(other, approval.owner(), approval.origin())),
                Stream.of(approval)).toList());
    }

    public synchronized void delete(String owner, String origin) {
        write(findAll().stream().filter(approval -> !isFor(approval, owner, origin)).toList());
    }

    private static boolean isFor(TargetApproval approval, String owner, String origin) {
        return Objects.equals(approval.owner(), owner) && approval.origin().equals(origin);
    }

    private List<TargetApproval> findAll() {
        return Files.isRegularFile(data.targetApprovals())
                ? JsonFiles.read(data.targetApprovals(), Document.class).approvals() : List.of();
    }

    private void write(List<TargetApproval> approvals) {
        JsonFiles.write(data.targetApprovals(), new Document(approvals));
    }

    private record Document(List<TargetApproval> approvals) {
    }
}
