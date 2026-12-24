package com.kronos.benchmark.mock.common.security;

import com.kronos.benchmark.mock.common.config.MockProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Accepts the management key as a bearer token or in an API key header, depending on the settings. */
class ManagementKeyFilter extends OncePerRequestFilter {

    private final String header;
    private final byte[] expected;

    ManagementKeyFilter(MockProperties properties) {
        boolean bearer = properties.managementHeader() == null || properties.managementHeader().isBlank();
        this.header = bearer ? "Authorization" : properties.managementHeader();
        this.expected = ((bearer ? "Bearer " : "") + properties.managementKey()).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String actual = request.getHeader(header);
        // isEqual takes the same time for every wrong key, so the time does not reveal how much of it was right.
        if (actual != null && MessageDigest.isEqual(expected, actual.getBytes(StandardCharsets.UTF_8))) {
            SecurityContextHolder.getContext().setAuthentication(
                    UsernamePasswordAuthenticationToken.authenticated("management", null, List.of()));
        }
        chain.doFilter(request, response);
    }
}
