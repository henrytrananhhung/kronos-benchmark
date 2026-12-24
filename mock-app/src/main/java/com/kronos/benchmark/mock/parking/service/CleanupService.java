package com.kronos.benchmark.mock.parking.service;

import com.kronos.benchmark.mock.parking.model.Batch;
import com.kronos.benchmark.mock.parking.model.DeletedData;
import com.kronos.benchmark.mock.parking.repository.ParkingRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Removes a batch. Requests that are still running find their batch closed and change nothing. */
@Service
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class CleanupService {

    private final ParkingRepository repository;

    public DeletedData cleanUp(String batchId) {
        return repository.inTransaction(() -> {
            Batch batch = repository.findBatch(batchId);
            int users = batch == null ? 0 : batch.accounts().size();
            return new DeletedData(users, repository.closeBatch(batchId));
        });
    }
}
