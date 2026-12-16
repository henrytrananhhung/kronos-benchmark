package com.kronos.benchmark.core.model.configuration;

import java.util.Map;
import tools.jackson.databind.JsonNode;

/** Optional mapping for applications with their own seed format. A missing part means the standard format. */
public record SeedConfiguration(Request request, Response response) {

    public record Request(JsonNode body) {
    }

    /**
     * All values are JSON Pointers. Pointers inside an item start at that item.
     *
     * @param credentialsExpireAt null when the business APIs need no login
     */
    public record Response(String credentialsExpireAt, Booking booking, Spaces spaces, Users users) {
    }

    public record Booking(String open, String date, String price) {
    }

    public record Spaces(String items, String spaceId, String number, Map<String, String> data) {

        public Spaces {
            data = data == null ? Map.of() : Map.copyOf(data);
        }
    }

    public record Users(String items, String userId, Map<String, HeaderSource> headers, Map<String, String> data) {

        public Users {
            headers = headers == null ? Map.of() : Map.copyOf(headers);
            data = Map.copyOf(data);
        }
    }

    public record HeaderSource(String path, String prefix) {

        public HeaderSource {
            prefix = prefix == null ? "" : prefix;
        }
    }
}
