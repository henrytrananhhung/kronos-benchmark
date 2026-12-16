package com.kronos.benchmark.core.model.evidence;

/** The parts of the audit that are read page by page. */
public enum AuditSection {
    RESERVATIONS("reservations"),
    CHARGES("charges"),
    ACCOUNTS("accounts"),
    OPERATIONS("operations");

    private final String key;

    AuditSection(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }
}
