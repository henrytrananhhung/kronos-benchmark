package com.kronos.benchmark.core.model.monitoring;

/**
 * A Cloud SQL instance that a named Cloud Run service connects to.
 *
 * @param service   the named Cloud Run service
 * @param projectId the project of the instance, which can be another one
 * @param instance  the ID of the Cloud SQL instance
 */
public record DatabaseLink(String service, String projectId, String instance) {
}
