package com.kronos.benchmark.portal.dto.monitoring;

/** Whether an application takes part in infrastructure monitoring. */
public enum MonitoringStatus {
    NOT_SET_UP,
    /** An administrator has to approve the project once. */
    WAITING,
    APPROVED
}
