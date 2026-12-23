package com.kronos.benchmark.core.model.evidence;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** The parts of the audit that are read page by page. */
@Getter
@RequiredArgsConstructor
public enum AuditSection {
    RESERVATIONS("reservations"),
    CHARGES("charges"),
    ACCOUNTS("accounts"),
    OPERATIONS("operations");

    private final String key;
}
