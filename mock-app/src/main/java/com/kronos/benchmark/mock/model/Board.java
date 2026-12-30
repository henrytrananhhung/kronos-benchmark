package com.kronos.benchmark.mock.model;

import java.time.LocalDate;
import java.util.Set;

/** The spaces that are reserved on one day. */
public record Board(LocalDate date, Set<Integer> reservedSpaces) {
}
