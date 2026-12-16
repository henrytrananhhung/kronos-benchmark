package com.kronos.benchmark.portal.dto.response;

/**
 * One call to a seed, audit or cleanup endpoint with a correct answer. Both bodies are JSON text.
 *
 * @param call    "seed", "audit" or "cleanup"
 * @param section the part of the audit, or null
 * @param path    the standard path
 */
public record IntegrationExampleResponse(String call, String section, String path, String request, String answer) {
}
