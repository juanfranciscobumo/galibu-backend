package com.galibu.backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class MonitorResourcesConfigTest {

    @Test
    void prototypeAssetsArePackagedInMonitorResources() {
        assertThat(new ClassPathResource("monitor/prototipo/index.html").exists()).isTrue();
        assertThat(new ClassPathResource("monitor/prototipo/styles.css").exists()).isTrue();
        assertThat(new ClassPathResource("monitor/prototipo/app.js").exists()).isTrue();
        assertThat(new ClassPathResource("monitor/prototipo/assets/logo.png").exists()).isTrue();
    }
}
