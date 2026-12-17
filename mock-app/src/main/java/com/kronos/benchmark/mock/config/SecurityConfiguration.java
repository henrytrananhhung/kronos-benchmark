package com.kronos.benchmark.mock.config;

import com.kronos.benchmark.mock.model.Fault;
import com.kronos.benchmark.mock.repository.ParkingRepository;
import com.kronos.benchmark.mock.security.ManagementKeyFilter;
import com.kronos.benchmark.mock.security.UnauthorizedResponse;
import com.kronos.benchmark.mock.security.UserTokenFilter;
import com.kronos.benchmark.mock.service.FaultInjector;
import com.kronos.benchmark.mock.service.WalletService;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/** Two separate logins: the management key for seed, audit and cleanup, and user tokens for the business APIs. */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

    @Bean
    @Order(1)
    SecurityFilterChain managementChain(HttpSecurity http, MockProperties properties) throws Exception {
        MockProperties.Paths paths = properties.paths();
        stateless(http.securityMatcher(paths.seed(), paths.audit(), paths.cleanup()),
                HttpServletResponse.SC_UNAUTHORIZED);
        if (properties.managementOpen()) {
            return http.authorizeHttpRequests(requests -> requests.anyRequest().permitAll()).build();
        }
        return http.authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
                .addFilterBefore(new ManagementKeyFilter(properties), UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain userChain(HttpSecurity http, ParkingRepository repository, Clock clock,
            MockProperties properties, FaultInjector faults, WalletService wallet) throws Exception {
        int refusal = faults.isEnabled(Fault.UNCLEAR_REFUSAL)
                ? HttpServletResponse.SC_BAD_REQUEST : HttpServletResponse.SC_UNAUTHORIZED;
        return stateless(http, refusal)
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/actuator/health").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(new UserTokenFilter(repository, clock, properties.userTokenHeader(),
                        properties.userIdHeader(), faults, wallet),
                        UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    private static HttpSecurity stateless(HttpSecurity http, int refusal) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(
                        (request, response, exception) -> UnauthorizedResponse.write(response, refusal)));
    }

    /** There are no password logins. Without this bean, Spring Boot creates a default user and logs its password. */
    @Bean
    UserDetailsService noPasswordLogins() {
        return name -> {
            throw new UsernameNotFoundException("There are no password logins");
        };
    }
}
