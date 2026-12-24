package com.kronos.benchmark.mock.common.security;

import com.kronos.benchmark.mock.common.config.MockProperties;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * The management key for seed, audit and cleanup. It comes first and takes only these three addresses; the chain of a
 * business specification comes after it and takes the rest.
 */
@Configuration(proxyBeanMethods = false)
class ManagementSecurity {

    @Bean
    @Order(1)
    SecurityFilterChain managementChain(HttpSecurity http, MockProperties properties) throws Exception {
        MockProperties.Paths paths = properties.paths();
        StatelessSecurity.apply(http.securityMatcher(paths.seed(), paths.audit(), paths.cleanup()),
                HttpServletResponse.SC_UNAUTHORIZED);
        if (properties.managementOpen()) {
            return http.authorizeHttpRequests(requests -> requests.anyRequest().permitAll()).build();
        }
        return http.authorizeHttpRequests(requests -> requests.anyRequest().authenticated())
                .addFilterBefore(new ManagementKeyFilter(properties), UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
