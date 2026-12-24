package com.kronos.benchmark.mock.common.security;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;

/** What every chain of the application has in common: no session, no CSRF token and one answer without a valid login. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class StatelessSecurity {

    /** @param refusal status of the answer without a valid login: 401, or another one for a deliberate mistake */
    public static HttpSecurity apply(HttpSecurity http, int refusal) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(
                        (request, response, exception) -> UnauthorizedResponse.write(response, refusal)));
    }
}
