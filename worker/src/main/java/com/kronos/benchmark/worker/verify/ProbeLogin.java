package com.kronos.benchmark.worker.verify;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** How a request says who sends it. */
@Getter(AccessLevel.PACKAGE)
@RequiredArgsConstructor
public enum ProbeLogin {
    MISSING("without a login"),
    INVALID("with a changed login"),
    /** Shows that the request itself is right, so that a refusal of the others has only one reason. */
    VALID("with a valid login");

    private final String words;
}
