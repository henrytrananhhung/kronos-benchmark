package com.kronos.benchmark.worker.model;

import com.kronos.benchmark.core.model.seed.Booking;
import com.kronos.benchmark.core.model.seed.SeededSpace;
import com.kronos.benchmark.core.model.seed.SeededUser;
import java.util.List;

/** All test data of one batch. The users hold confidential login data. */
public record SeededBatch(Booking booking, List<SeededSpace> spaces, List<SeededUser> users) {

    public SeededBatch {
        spaces = List.copyOf(spaces);
        users = List.copyOf(users);
    }
}
