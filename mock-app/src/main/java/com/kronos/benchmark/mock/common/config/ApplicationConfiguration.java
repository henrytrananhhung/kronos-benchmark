package com.kronos.benchmark.mock.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

@Configuration(proxyBeanMethods = false)
class ApplicationConfiguration {

    @Bean
    Clock clock(MockProperties properties) {
        return Clock.offset(Clock.systemUTC(), properties.clockOffset());
    }

    /** There are no password logins. Without this bean, Spring Boot creates a default user and logs its password. */
    @Bean
    UserDetailsService noPasswordLogins() {
        return name -> {
            throw new UsernameNotFoundException("There are no password logins");
        };
    }
}
