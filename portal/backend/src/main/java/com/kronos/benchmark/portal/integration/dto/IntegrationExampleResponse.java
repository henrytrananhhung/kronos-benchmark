package com.kronos.benchmark.portal.integration.dto;

/**
 * One call to a seed, audit or cleanup endpoint with a correct answer. All bodies are JSON text.
 *
 * @param call           "seed", "audit" or "cleanup"
 * @param section        the part of the audit, or null
 * @param variant        null for the usual case, or the special case that the answer shows, such as "no-login"
 * @param path           the standard path
 * @param answer         an answer that is short enough to read
 * @param completeAnswer the answer with every user and space when {@code answer} is shortened, or else null
 */
public record IntegrationExampleResponse(String call, String section, String variant, String path, String request,
        String answer, String completeAnswer) {
}
