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

/**
 * Finds the user for a bearer token, or for a bare token in another header when one is configured. Without a login,
 * the user is named by a header such as X-User-Id; that is an identifier, not a login. While a request of a batch runs,
 * the batch does not count as settled.
 */
public class UserTokenFilter extends OncePerRequestFilter {

    private static final String PREFIX = "Bearer ";

    private final ParkingRepository repository;
    private final Clock clock;
    private final String tokenHeader;
    private final String userIdHeader;

    /**
     * @param tokenHeader  name of the other header, or empty
     * @param userIdHeader name of the header with the user ID when the business APIs need no login, or empty
     */
    public UserTokenFilter(ParkingRepository repository, Clock clock, String tokenHeader, String userIdHeader) {
        this.repository = repository;
        this.clock = clock;
        this.tokenHeader = tokenHeader;
        this.userIdHeader = userIdHeader;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Account account = userIdHeader.isEmpty()
                ? findAccount(findToken(request))
                : repository.findByUserId(request.getHeader(userIdHeader));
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

    private String findToken(HttpServletRequest request) {
        String bearer = request.getHeader("Authorization");
        if (bearer != null && bearer.startsWith(PREFIX)) {
            return bearer.substring(PREFIX.length());
        }
        return tokenHeader.isEmpty() ? null : request.getHeader(tokenHeader);
    }

    private Account findAccount(String token) {
        if (token == null) {
            return null;
        }
        Account account = repository.findByToken(token);
        boolean expired = account != null
                && account.batch() != null
                && clock.instant().isAfter(account.batch().credentialsExpireAt());
        return expired ? null : account;
    }
}
