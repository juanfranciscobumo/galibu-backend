package com.galibu.backend.auth;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.galibu.backend.devices.DeviceService;
import com.galibu.backend.security.JwtService;
import org.junit.jupiter.api.Test;

class AuthControllerTest {

    private static final String SECRET = "test-secret-that-is-long-enough-for-hs256-bits!!";

    private final AuthService authService = mock(AuthService.class);
    private final PasswordResetService passwordResetService = mock(PasswordResetService.class);
    private final DeviceService deviceService = mock(DeviceService.class);
    private final JwtService jwtService = new JwtService(SECRET, 60, 30);
    private final AuthController controller =
        new AuthController(authService, passwordResetService, deviceService, jwtService);

    @Test
    void logoutWithValidAccessTokenRevokesSessionAndDevices() {
        String token = jwtService.generateAccessToken("user-1", "a@test.com", "CLIENT", 2);
        when(authService.logout("user-1", 2)).thenReturn(true);

        controller.logout("Bearer " + token, null);

        verify(authService).logout("user-1", 2);
        verify(deviceService).removeUserTokens("user-1");
    }

    @Test
    void logoutWithExpiredAccessTokenStillRevokes() {
        JwtService expiredIssuer = new JwtService(SECRET, -1, 30);
        String token = expiredIssuer.generateAccessToken("user-1", "a@test.com", "CLIENT", 5);
        when(authService.logout("user-1", 5)).thenReturn(true);

        controller.logout("Bearer " + token, null);

        verify(authService).logout("user-1", 5);
        verify(deviceService).removeUserTokens("user-1");
    }

    @Test
    void logoutWithTamperedTokenIsNoOp() {
        String token = jwtService.generateAccessToken("user-1", "a@test.com", "CLIENT", 2);
        int pos = token.length() - 5;
        char replacement = token.charAt(pos) == 'A' ? 'B' : 'A';
        String tampered = token.substring(0, pos) + replacement + token.substring(pos + 1);

        controller.logout("Bearer " + tampered, null);

        verify(authService, never()).logout(eq("user-1"), eq(2));
        verify(deviceService, never()).removeUserTokens(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void logoutWithoutCredentialsIsNoOp() {
        controller.logout(null, null);

        verify(authService, never()).logout(org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any());
        verify(deviceService, never()).removeUserTokens(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void logoutWhenAlreadyRevokedDoesNotRemoveDevices() {
        String token = jwtService.generateAccessToken("user-1", "a@test.com", "CLIENT", 2);
        when(authService.logout("user-1", 2)).thenReturn(false);

        controller.logout("Bearer " + token, null);

        verify(authService).logout("user-1", 2);
        verify(deviceService, never()).removeUserTokens("user-1");
    }
}
