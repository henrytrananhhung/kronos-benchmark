package com.kronos.benchmark.core.mapper;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** The one JSON setup of Kronos. Decimals are read as BigDecimal, never as floating point. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class JsonMappers {

    private static final JsonMapper STANDARD = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
            .build();

    public static JsonMapper standard() {
        return STANDARD;
    }
}
