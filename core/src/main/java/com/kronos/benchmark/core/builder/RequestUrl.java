package com.kronos.benchmark.core.builder;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Joins the base URL of an application with the path of one API. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RequestUrl {

    /** @param path starts with a slash, or is empty */
    public static String of(String baseUrl, String path) {
        return (baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl) + path;
    }
}
