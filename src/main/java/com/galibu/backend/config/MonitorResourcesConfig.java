package com.galibu.backend.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sirve el prototipo interactivo de Bues App dentro del dashboard del monitor
 * en {@code /monitor/prototipo/**}. Los archivos viven en
 * {@code classpath:/monitor/prototipo/} y quedan protegidos por la misma
 * sesión del monitor ({@code /monitor/**}).
 */
@Configuration
public class MonitorResourcesConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/monitor/prototipo/**")
            .addResourceLocations("classpath:/monitor/prototipo/")
            .setCacheControl(CacheControl.noStore());
    }
}
