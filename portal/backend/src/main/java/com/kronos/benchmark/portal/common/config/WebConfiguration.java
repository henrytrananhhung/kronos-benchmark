package com.kronos.benchmark.portal.common.config;

import com.kronos.benchmark.core.storage.DataLayout;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.WebContentInterceptor;

@Configuration
class WebConfiguration implements WebMvcConfigurer {

    private static final String ENTRY_PAGE = "/index.html";

    /** Angular decides what to show for its own addresses, also after a reload. */
    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        for (String page : new String[] {"/", "/my-app/**", "/run", "/reports/**", "/admin/**"}) {
            registry.addViewController(page).setViewName("forward:" + ENTRY_PAGE);
        }
    }

    /**
     * No browser keeps the entry page: it names the files of one release, and after a deployment or a rollback those are
     * gone. The files themselves may be kept, because a changed one gets another name.
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        WebContentInterceptor interceptor = new WebContentInterceptor();
        interceptor.setCacheControl(CacheControl.noStore());
        registry.addInterceptor(interceptor).addPathPatterns(ENTRY_PAGE);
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
