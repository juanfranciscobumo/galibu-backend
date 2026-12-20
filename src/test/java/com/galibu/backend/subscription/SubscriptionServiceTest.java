package com.galibu.backend.subscription;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.galibu.backend.jobs.JobRepository;
import com.galibu.backend.monitor.AppConfigService;
import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class SubscriptionServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final JobRepository jobs = mock(JobRepository.class);
    private final SubscriptionRepository subscriptions = mock(SubscriptionRepository.class);
    private final AppConfigService appConfig = mock(AppConfigService.class);
    private final SubscriptionService service = new SubscriptionService(users, jobs, subscriptions, appConfig);

    @org.junit.jupiter.api.BeforeEach
    void setUpAppConfig() {
        when(appConfig.getDouble(anyString(), anyDouble())).thenAnswer(inv -> inv.getArgument(1));
    }

    private User stubUser(String plan, String status, Long expiresAt, long usedServices) {
        User user = new User();
        user.setId("pro-1");
        user.setSubscriptionPlan(plan);
        user.setSubscriptionStatus(status);
        user.setSubscriptionExpiresAt(expiresAt);
        when(users.findById("pro-1")).thenReturn(Optional.of(user));
        when(jobs.countServicesByProfessionalId(eq("pro-1"), any())).thenReturn(usedServices);
        return user;
    }

    @Test
    void assertCanWorkAllowsWithinFreeQuota() {
        stubUser("FREE", "NONE", null, 2);

        assertDoesNotThrow(() -> service.assertCanWork("pro-1"));
    }

    @Test
    void assertCanWorkBlocksWhenFreeQuotaExhausted() {
        stubUser("FREE", "NONE", null, 3);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.assertCanWork("pro-1"));
        assertEquals(HttpStatus.PAYMENT_REQUIRED, ex.getStatusCode());
    }

    @Test
    void assertCanWorkAllowsActiveProRegardlessOfUsed() {
        stubUser("PRO", "ACTIVE", System.currentTimeMillis() + 86_400_000L, 12);

        assertDoesNotThrow(() -> service.assertCanWork("pro-1"));
    }

    @Test
    void assertCanStartCountedServiceAllowsThirdAcceptedService() {
        stubUser("FREE", "NONE", null, 3);

        assertDoesNotThrow(() -> service.assertCanStartCountedService("pro-1"));
    }

    @Test
    void assertCanStartCountedServiceBlocksStockpileAboveQuota() {
        stubUser("FREE", "NONE", null, 4);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.assertCanStartCountedService("pro-1"));
        assertEquals(HttpStatus.PAYMENT_REQUIRED, ex.getStatusCode());
    }

    @Test
    void assertCanStartCountedServiceAllowsActivePro() {
        stubUser("PRO", "ACTIVE", System.currentTimeMillis() + 86_400_000L, 9);

        assertDoesNotThrow(() -> service.assertCanStartCountedService("pro-1"));
    }

    @Test
    void assertCanWorkBlocksSuspendedProfessionalEvenWithActiveSubscription() {
        User user = stubUser("PRO", "ACTIVE", System.currentTimeMillis() + 86_400_000L, 0);
        user.setProfessionalBlocked(true);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.assertCanWork("pro-1"));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
    }

    @Test
    void meExposesPeriodStartFromLatestPlan() {
        long day = 24L * 60 * 60 * 1000;
        long expiresAt = System.currentTimeMillis() + 200L * day;
        stubUser("PRO", "ACTIVE", expiresAt, 0);
        Subscription latest = new Subscription();
        latest.setPlan("YEARLY");
        when(subscriptions.findFirstByUserIdOrderByCreatedAtDesc("pro-1"))
            .thenReturn(Optional.of(latest));

        var dto = service.me("pro-1");

        assertEquals(expiresAt - 365L * day, dto.periodStart);
        assertEquals(expiresAt, dto.expiresAt);
    }

    @Test
    void meHasNoPeriodStartWithoutActivePro() {
        stubUser("FREE", "NONE", null, 1);

        var dto = service.me("pro-1");

        assertEquals(null, dto.periodStart);
    }

    @Test
    void priceForUserUsesCustomOverrideOverGlobal() {
        User user = stubUser("FREE", "NONE", null, 0);
        user.setCustomMonthlyPrice(15000.0);

        assertEquals(15000.0, service.priceForUserId("pro-1", "MONTHLY"), 0.01);
    }

    @Test
    void priceForUserUsesGlobalConfigWhenNoOverride() {
        stubUser("FREE", "NONE", null, 0);
        when(appConfig.getDouble(eq("subscription.monthlyPrice"), anyDouble())).thenReturn(25000.0);

        assertEquals(25000.0, service.priceForUserId("pro-1", "MONTHLY"), 0.01);
    }
}
