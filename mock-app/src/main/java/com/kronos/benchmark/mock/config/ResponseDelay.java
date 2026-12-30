package com.kronos.benchmark.mock.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Makes the business APIs as slow as configured, to imitate an application under pressure. */
@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class ResponseDelay implements WebMvcConfigurer, HandlerInterceptor {

    private final MockProperties properties;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        if (properties.responseDelay().isPositive()) {
            registry.addInterceptor(this).addPathPatterns(
                    "/api/spaces", "/api/reservations", "/api/wallet/**", "/v2/**");
        }
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws InterruptedException {
        Thread.sleep(properties.responseDelay());
        return true;
    }
}
