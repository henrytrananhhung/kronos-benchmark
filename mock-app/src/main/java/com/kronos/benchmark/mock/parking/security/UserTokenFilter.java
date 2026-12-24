package com.kronos.benchmark.mock.parking.security;

import com.kronos.benchmark.mock.parking.model.Account;
import com.kronos.benchmark.mock.parking.model.Batch;
import com.kronos.benchmark.mock.parking.model.Fault;
import com.kronos.benchmark.mock.parking.repository.ParkingRepository;
import com.kronos.benchmark.mock.parking.service.FaultInjector;
import com.kronos.benchmark.mock.parking.service.WalletService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Finds the user for a bearer token, or for a bare token in another header when one is configured. Without a login,
 * the user is named by a header such as X-User-Id; that is an identifier, not a login. While a request of a batch runs,
 * the batch does not count as settled.
 */
class UserTokenFilter extends OncePerRequestFilter {

    private static final String PREFIX = "Bearer ";

    private final ParkingRepository repository;
    private final Clock clock;
    private final String tokenHeader;
    private final String userIdHeader;
    private final FaultInjector faults;
    private final WalletService wallet;

    /**
     * @param tokenHeader  name of the other header, or empty
     * @param userIdHeader name of the header with the user ID when the business APIs need no login, or empty
     */
    UserTokenFilter(ParkingRepository repository, Clock clock, String tokenHeader, String userIdHeader,
            FaultInjector faults, WalletService wallet) {
        this.faults = faults;
        this.wallet = wallet;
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
            account = mistake(request);
        }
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

    /** The user that a deliberate mistake takes for a request without a valid login, or null. */
    private Account mistake(HttpServletRequest request) {
        if (!request.getRequestURI().startsWith("/api/")) {
            return null;
        }
        if (faults.isEnabled(Fault.REFUSED_BUT_STORED) && repository.anyAccount() != null) {
            wallet.deposit(repository.anyAccount(), UUID.randomUUID().toString(), 1);
        }
        boolean accepted = faults.isEnabled(Fault.NO_LOGIN_CHECK)
                || faults.isEnabled(Fault.TOKEN_NOT_CHECKED) && findToken(request) != null;
        return accepted ? repository.anyAccount() : null;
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
