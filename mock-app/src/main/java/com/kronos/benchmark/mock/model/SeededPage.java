package com.kronos.benchmark.mock.model;

import java.util.List;

/** The accounts of one seed request, with their batch. */
public record SeededPage(Batch batch, List<Account> accounts) {
}
