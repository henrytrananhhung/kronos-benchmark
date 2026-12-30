package com.kronos.benchmark.portal.security;

import com.kronos.benchmark.portal.config.PortalProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.util.Set;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Keeps other websites out. Locally there is no login, and every page that the user visits could otherwise send
 * requests to this computer: directly, or through a host name that suddenly points to it. In the cloud the same checks
 * run before {@code IdentityFilter}.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class LocalRequestFilter extends OncePerRequestFilter {

    private static final long LARGEST_BODY = 1_000_000;
    private static final Set<String> READING = Set.of("GET", "HEAD", "OPTIONS");

    private final PortalProperties properties;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("Content-Security-Policy", "default-src 'self'; style-src 'self' 'unsafe-inline'; "
                + "img-src 'self' data:; frame-ancestors 'none'; base-uri 'self'; form-action 'none'");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Referrer-Policy", "no-referrer");
        if (!properties.allowedHosts().contains(request.getServerName()) || !isOwnOrigin(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        boolean hasBody = !READING.contains(request.getMethod());
        if (hasBody && (request.getContentLengthLong() > LARGEST_BODY || request.getHeader("Transfer-Encoding") != null)) {
            response.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
            return;
        }
        chain.doFilter(request, response);
    }

    /** Browsers always send the origin with requests that change something. Tools such as curl send none. */
    private static boolean isOwnOrigin(HttpServletRequest request) {
        String origin = request.getHeader("Origin");
        if (origin == null) {
            return true;
        }
        try {
            return request.getHeader("Host").equalsIgnoreCase(URI.create(origin).getRawAuthority());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
