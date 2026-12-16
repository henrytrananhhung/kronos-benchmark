package com.kronos.benchmark.worker.model;

import java.util.Set;

/** The parking board as a user sees it: IDs of all spaces and of the reserved ones. */
public record BoardState(Set<String> all, Set<String> reserved) {

    public BoardState {
        all = Set.copyOf(all);
        reserved = Set.copyOf(reserved);
    }
}
