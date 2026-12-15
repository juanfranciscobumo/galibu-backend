package com.galibu.backend.monitor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.galibu.backend.devices.DeviceService;
import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class MonitorUserAdminServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final DeviceService devices = mock(DeviceService.class);
    private final MonitorUserAdminService service = new MonitorUserAdminService(users, devices);

    private User user(String status) {
        User user = new User();
        user.setId("u1");
        user.setEmail("ana@test.com");
        user.setName("Ana");
        user.setRole("PROFESSIONAL");
        user.setAccountStatus(status);
        user.setTokenVersion(2);
        user.setCurrentRefreshJti("jti-1");
        when(users.findById("u1")).thenReturn(Optional.of(user));
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));
        return user;
    }

    @Test
    void blockRevokesSessionAndSetsBlockedState() {
        User user = user(User.STATUS_ACTIVE);

        Map<String, Object> out = service.blockAccount("u1", true, "spam", "monitor");

        assertEquals("BLOCKED", user.getAccountStatus());
        assertEquals(3, user.getTokenVersion());
        assertNull(user.getCurrentRefreshJti());
        assertEquals("spam", user.getBlockedReason());
        assertEquals("BLOCKED", out.get("accountStatus"));
        verify(devices).removeUserTokens("u1");
    }

    @Test
    void unblockRestoresActiveState() {
        User user = user(User.STATUS_BLOCKED);
        user.setBlockedReason("spam");

        service.blockAccount("u1", false, null, "monitor");

        assertEquals(User.STATUS_ACTIVE, user.getAccountStatus());
        assertNull(user.getBlockedReason());
    }

    @Test
    void professionalBlockTogglesFlagOnly() {
        User user = user(User.STATUS_ACTIVE);

        service.setProfessionalBlocked("u1", true, "monitor");

        assertEquals(true, user.isProfessionalBlocked());
        assertEquals(User.STATUS_ACTIVE, user.getAccountStatus());
    }

    @Test
    void pricingValidatesAndClearsOverrides() {
        User user = user(User.STATUS_ACTIVE);

        service.setPricing("u1", 15000.0, null, "monitor");
        assertEquals(15000.0, user.getCustomMonthlyPrice());

        service.setPricing("u1", null, null, "monitor");
        assertNull(user.getCustomMonthlyPrice());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.setPricing("u1", -5.0, null, "monitor"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }
}
