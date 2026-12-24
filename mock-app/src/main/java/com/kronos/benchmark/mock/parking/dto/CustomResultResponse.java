package com.kronos.benchmark.mock.parking.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** This API answers with HTTP 200 even when it refuses. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CustomResultResponse(String result, String why) {

    public static final CustomResultResponse OK = new CustomResultResponse("OK", null);

    public static CustomResultResponse denied(String why) {
        return new CustomResultResponse("DENIED", why);
    }
}
