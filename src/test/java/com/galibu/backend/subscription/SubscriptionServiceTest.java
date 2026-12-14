package com.galibu.backend.subscription;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.galibu.backend.jobs.JobRepository;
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
    private final SubscriptionService service = new SubscriptionService(users, jobs, subscriptions);

    private void stubUser(String plan, String status, Long expiresAt, long usedServices) {
        User user = new User();
        user.setId("pro-1");
        user.setSubscriptionPlan(plan);
        user.setSubscriptionStatus(status);
        user.setSubscriptionExpiresAt(expiresAt);
        when(users.findById("pro-1")).thenReturn(Optional.of(user));
        when(jobs.countServicesByProfessionalId(eq("pro-1"), any())).thenReturn(usedServices);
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
}
