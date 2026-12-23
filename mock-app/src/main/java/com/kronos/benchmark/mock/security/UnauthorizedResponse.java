package com.kronos.benchmark.mock.security;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** The one 401 answer of the application. It does not say what exactly was wrong. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class UnauthorizedResponse {

    /** @param status 401, or another one for a deliberate mistake */
    public static void write(HttpServletResponse response, int status) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"code\":\"UNAUTHORIZED\",\"message\":\"Login data is missing or not valid\"}");
    }
}
