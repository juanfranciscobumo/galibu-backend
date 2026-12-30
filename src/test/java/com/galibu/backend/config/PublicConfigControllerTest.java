package com.galibu.backend.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.galibu.backend.monitor.AppConfigService;
import org.junit.jupiter.api.Test;

class PublicConfigControllerTest {

    private final AppConfigService config = mock(AppConfigService.class);
    private final PublicConfigController controller = new PublicConfigController(config);

    @Test
    void exposesCoachmarksAndScreenshotFlags() {
        when(config.getString("feature.allowScreenshots", "true")).thenReturn("false");
        when(config.getString("feature.coachmarks", "true")).thenReturn("false");

        assertThat(controller.publicConfig()).containsExactly(
            java.util.Map.entry("feature.allowScreenshots", "false"),
            java.util.Map.entry("feature.coachmarks", "false"));
    }

    @Test
    void neverExposesInternalKeys() {
        when(config.getString("feature.coachmarks", "true")).thenReturn("true");

        controller.publicConfig();

        verify(config).getString("feature.coachmarks", "true");
        verify(config).getString("feature.allowScreenshots", "true");
        verify(config, never()).getString(eq("subscription.monthlyPrice"), anyString());
        verify(config, never()).getString(eq("alert.errorRate.critical"), anyString());
    }
}
