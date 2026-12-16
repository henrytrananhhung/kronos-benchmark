package com.kronos.benchmark.mock.security;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/** The one 401 answer of the application. It does not say what exactly was wrong. */
public final class UnauthorizedResponse {

    private UnauthorizedResponse() {
    }

    public static void write(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.getWriter().write("{\"code\":\"UNAUTHORIZED\",\"message\":\"Login data is missing or not valid\"}");
    }
}
