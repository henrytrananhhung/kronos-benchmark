package com.kronos.benchmark.portal.common.config;

import com.kronos.benchmark.core.storage.DataLayout;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
class WebConfiguration implements WebMvcConfigurer {

    /** Angular decides what to show for its own addresses, also after a reload. */
    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        for (String page : new String[] {"/", "/my-app/**", "/run", "/reports/**", "/admin/**"}) {
            registry.addViewController(page).setViewName("forward:/index.html");
        }
    }

    @Bean
    DataLayout dataLayout(PortalProperties properties) {
        return new DataLayout(properties.dataDirectory());
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
