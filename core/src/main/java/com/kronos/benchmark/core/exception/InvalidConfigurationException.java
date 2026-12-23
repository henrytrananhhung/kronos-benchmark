package com.kronos.benchmark.core.exception;

import com.kronos.benchmark.core.validator.ValidationIssue;
import java.util.List;
import lombok.Getter;

/** The participant configuration has errors. */
public class InvalidConfigurationException extends KronosException {

    @Getter
    private final List<ValidationIssue> issues;

    public InvalidConfigurationException(List<ValidationIssue> issues) {
        super("The configuration has " + issues.size() + (issues.size() == 1 ? " problem" : " problems"));
        this.issues = List.copyOf(issues);
    }
}
