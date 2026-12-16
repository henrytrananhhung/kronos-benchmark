package com.kronos.benchmark.mock.security;

import com.kronos.benchmark.mock.model.Account;
import com.kronos.benchmark.mock.model.Batch;
import com.kronos.benchmark.mock.repository.ParkingRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Finds the user for a bearer token. While a request of a batch runs, the batch does not count as settled. */
public class UserTokenFilter extends OncePerRequestFilter {

    private static final String PREFIX = "Bearer ";

    private final ParkingRepository repository;
    private final Clock clock;

    public UserTokenFilter(ParkingRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Account account = findAccount(request.getHeader("Authorization"));
        if (account == null) {
            chain.doFilter(request, response);
            return;
        }
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(account, null, List.of()));
        Batch batch = account.batch();
        if (batch == null) {
            chain.doFilter(request, response);
            return;
        }
        batch.requestStarted();
        try {
            chain.doFilter(request, response);
        } finally {
            batch.requestEnded();
        }
    }

    private Account findAccount(String header) {
        if (header == null || !header.startsWith(PREFIX)) {
            return null;
        }
        Account account = repository.findByToken(header.substring(PREFIX.length()));
        boolean expired = account != null
                && account.batch() != null
                && clock.instant().isAfter(account.batch().credentialsExpireAt());
        return expired ? null : account;
    }
}
