package com.kronos.benchmark.core.model.seed;

import java.time.Instant;
import java.util.List;

/**
 * One seed answer in normalized form.
 *
 * @param credentialsExpireAt null when the business APIs need no login
 */
public record SeedPage(Instant credentialsExpireAt, Booking booking, List<SeededSpace> spaces, List<SeededUser> users) {

    public SeedPage {
        spaces = List.copyOf(spaces);
        users = List.copyOf(users);
    }
}
