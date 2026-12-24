package com.kronos.benchmark.mock.parking.security;

import com.kronos.benchmark.mock.common.config.MockProperties;
import com.kronos.benchmark.mock.common.security.StatelessSecurity;
import com.kronos.benchmark.mock.parking.model.Fault;
import com.kronos.benchmark.mock.parking.repository.ParkingRepository;
import com.kronos.benchmark.mock.parking.service.FaultInjector;
import com.kronos.benchmark.mock.parking.service.WalletService;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/** User tokens for the business APIs, separate from the management key. */
@Configuration(proxyBeanMethods = false)
class ParkingSecurity {

    @Bean
    @Order(2)
    SecurityFilterChain userChain(HttpSecurity http, ParkingRepository repository, Clock clock,
            MockProperties properties, FaultInjector faults, WalletService wallet) throws Exception {
        int refusal = faults.isEnabled(Fault.UNCLEAR_REFUSAL)
                ? HttpServletResponse.SC_BAD_REQUEST : HttpServletResponse.SC_UNAUTHORIZED;
        return StatelessSecurity.apply(http, refusal)
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/actuator/health").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(new UserTokenFilter(repository, clock, properties.userTokenHeader(),
                        properties.userIdHeader(), faults, wallet),
                        UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
