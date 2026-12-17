package com.kronos.benchmark.mock.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ApplicationConfiguration {

    @Bean
    Clock clock(MockProperties properties) {
        return Clock.offset(Clock.systemUTC(), properties.clockOffset());
    }
}
