package com.kronos.benchmark.portal.access.security;

import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.security.IapTokenVerifier;
import com.kronos.benchmark.portal.access.repository.AccessRepository;
import com.kronos.benchmark.portal.access.repository.ParticipantDirectory;
import com.kronos.benchmark.portal.common.config.PortalProperties;
import com.kronos.benchmark.portal.common.config.PortalProperties.AuthMode;
import com.kronos.benchmark.portal.common.dto.ErrorResponse;
import com.kronos.benchmark.portal.common.security.CurrentUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Knows who is asking, after {@code LocalRequestFilter} has kept other websites out. Locally there is no login. In the
 * cloud, Identity-Aware Proxy signs the person in with Google; this filter checks IAP's token itself and then the
 * access file. Only the load balancer's health check needs neither.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 5)
@Slf4j
class IdentityFilter extends OncePerRequestFilter {

    private static final String HEALTH = "/actuator/health";

    private final AuthMode mode;
    private final IapTokenVerifier verifier;
    private final AccessRepository access;
    private final ParticipantDirectory participants;
    private final Clock clock;

    @Autowired
    IdentityFilter(PortalProperties properties, AccessRepository access, ParticipantDirectory participants) {
        this(properties.auth().mode(), properties.auth().mode() == AuthMode.IAP
                ? IapTokenVerifier.forGoogle(properties.auth().iapKeys(), properties.auth().iapAudience())
                : null, access, participants, Clock.systemUTC());
    }

    IdentityFilter(AuthMode mode, IapTokenVerifier verifier, AccessRepository access, ParticipantDirectory participants,
            Clock clock) {
        this.mode = mode;
        this.verifier = verifier;
        this.access = access;
        this.participants = participants;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (mode == AuthMode.LOCAL) {
            request.setAttribute(CurrentUser.ATTRIBUTE, CurrentUser.LOCAL);
            chain.doFilter(request, response);
            return;
        }
        if ("GET".equals(request.getMethod()) && HEALTH.equals(request.getRequestURI())) {
            chain.doFilter(request, response);
            return;
        }
        String token = request.getHeader(IapTokenVerifier.HEADER);
        if (token == null || token.isBlank()) {
            refuse(response, HttpServletResponse.SC_UNAUTHORIZED, "SIGNED_OUT",
                    "You are not signed in. Reload the page to sign in with Google");
            return;
        }
        IapTokenVerifier.Identity identity;
        try {
            identity = verifier.verify(token);
        } catch (IapTokenVerifier.InvalidTokenException e) {
            LOG.info("IAP token refused: {}", e.getMessage());
            refuse(response, HttpServletResponse.SC_UNAUTHORIZED, "SIGNED_OUT",
                    "Your sign-in could not be confirmed. Reload the page to sign in with Google again");
            return;
        }
        AccessRepository.Access current = access.load();
        boolean admin = current.isAdmin(identity.email());
        // Participants come from the IAP policy, as the monitor read it (decision 107); administrators from access.json.
        // Until the switch, access.json still lists the participants, and they enter as before.
        if (!admin && !current.listsParticipants() && !participants.freshness(clock.instant()).admitsParticipants()) {
            LOG.warn("Refused {}: the list of participants is missing or older than {}", identity.email(),
                    ParticipantDirectory.USABLE);
            refuse(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "ACCESS_STATE_STALE",
                    "Kronos cannot confirm right now who may use it. Try again in a few minutes; if this lasts, tell a"
                            + " Kronos administrator");
            return;
        }
        if (!admin && !isParticipant(current, identity.email())) {
            LOG.info("Refused {}: not registered", identity.email());
            refuse(response, HttpServletResponse.SC_FORBIDDEN, "NOT_REGISTERED", identity.email()
                    + " is not registered for Kronos. Ask a Kronos administrator for access");
            return;
        }
        request.setAttribute(CurrentUser.ATTRIBUTE, new CurrentUser(identity.email(), admin));
        chain.doFilter(request, response);
    }

    private boolean isParticipant(AccessRepository.Access current, String email) {
        if (current.listsParticipants()) {
            return current.participants().contains(email);
        }
        return !participants.removalPending(email)
                && participants.snapshot().map(snapshot -> snapshot.participants().contains(email)).orElse(false);
    }

    private static void refuse(HttpServletResponse response, int status, String code, String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader("Cache-Control", "no-store");
        JsonMappers.standard().writeValue(response.getOutputStream(), new ErrorResponse(code, message, List.of()));
    }
}
