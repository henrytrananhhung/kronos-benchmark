package com.kronos.benchmark.core.validator;

import java.util.List;
import java.util.stream.Stream;

/**
 * All findings about a configuration.
 *
 * @param structure findings about its form. The meaning is checked only for the parts without such findings
 * @param parts     the parts whose form is right
 */
public record ConfigurationFindings(
        List<ValidationIssue> structure, FinishedParts parts, List<ValidationIssue> meaning) {

    public List<ValidationIssue> all() {
        return Stream.concat(structure.stream(), meaning.stream()).toList();
    }
}
