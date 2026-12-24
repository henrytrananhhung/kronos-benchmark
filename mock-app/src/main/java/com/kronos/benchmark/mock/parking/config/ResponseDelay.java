package com.kronos.benchmark.mock.parking.config;

import com.kronos.benchmark.mock.common.config.MockProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Makes the business APIs as slow as configured, to imitate an application under pressure. */
@Configuration(proxyBeanMethods = false)
class ResponseDelay implements WebMvcConfigurer, HandlerInterceptor {

    private final Duration delay;

    ResponseDelay(MockProperties properties) {
        this.delay = properties.responseDelay();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        if (delay.isPositive()) {
            registry.addInterceptor(this).addPathPatterns(
                    "/api/spaces", "/api/reservations", "/api/wallet/**", "/v2/**");
        }
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws InterruptedException {
        Thread.sleep(delay);
        return true;
    }
}
