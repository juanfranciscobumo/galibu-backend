package com.galibu.backend.auth;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.galibu.backend.devices.DeviceService;
import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.web.server.ResponseStatusException;

class PasswordResetServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordResetTokenRepository tokens = mock(PasswordResetTokenRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final MailService mail = mock(MailService.class);
    private final DeviceService devices = mock(DeviceService.class);
    private final PasswordResetService service =
        new PasswordResetService(users, tokens, passwordEncoder, mail, fakeTxManager(), devices);

    /** TransactionManager falso: cada transacción se completa en seco al instante. */
    private static PlatformTransactionManager fakeTxManager() {
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any(TransactionDefinition.class))).thenAnswer(inv -> {
            TransactionStatus status = mock(TransactionStatus.class);
            when(status.isNewTransaction()).thenReturn(true);
            return status;
        });
        return txManager;
    }

    private User activeUser() {
        User user = new User();
        user.setId("u1");
        user.setEmail("ana@test.com");
        user.setAuthProvider("LOCAL");
        user.setTokenVersion(7);
        return user;
    }

    private PasswordResetToken token(int failedAttempts) {
        PasswordResetToken token = new PasswordResetToken();
        token.setId("t1");
        token.setUserId("u1");
        token.setTokenHash("hash");
        token.setExpiresAt(System.currentTimeMillis() + 600_000L);
        token.setUsed(false);
        token.setFailedAttempts(failedAttempts);
        return token;
    }

    private void stubPendingToken(User user, PasswordResetToken token) {
        when(users.findByEmail("ana@test.com")).thenReturn(Optional.of(user));
        when(tokens.findTopByUserIdAndUsedFalseAndExpiresAtGreaterThanOrderByCreatedAtDesc(
            eq("u1"), anyLong())).thenReturn(Optional.of(token));
        when(tokens.findById("t1")).thenReturn(Optional.of(token));
        when(tokens.save(any(PasswordResetToken.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void wrongCodeIncrementsFailedAttemptsPersistently() {
        User user = activeUser();
        PasswordResetToken token = token(2);
        stubPendingToken(user, token);
        when(passwordEncoder.matches("000000", "hash")).thenReturn(false);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.resetPassword("Ana@Test.com ", "000000", "newPassword123"));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertEquals(3, token.getFailedAttempts());
        assertFalse(token.isUsed());
        verify(tokens).save(token);
        verify(tokens, never()).invalidateActiveForUser(any());
        verify(devices, never()).removeUserTokens(any());
    }

    @Test
    void wrongCodeAtLimitBlocksTheCode() {
        User user = activeUser();
        PasswordResetToken token = token(4);
        stubPendingToken(user, token);
        when(passwordEncoder.matches("000000", "hash")).thenReturn(false);

        assertThrows(ResponseStatusException.class,
            () -> service.resetPassword("ana@test.com", "000000", "newPassword123"));

        assertEquals(5, token.getFailedAttempts());
        assertTrue(token.isUsed());
        verify(tokens).save(token);
        verify(tokens).invalidateActiveForUser("u1");
    }

    @Test
    void correctCodeChangesPasswordInvalidatesTokensAndDevices() {
        User user = activeUser();
        PasswordResetToken token = token(0);
        stubPendingToken(user, token);
        when(passwordEncoder.matches("123456", "hash")).thenReturn(true);
        when(passwordEncoder.encode("newPassword123")).thenReturn("newhash");
        when(users.findById("u1")).thenReturn(Optional.of(user));
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        service.resetPassword("ana@test.com", "123456", "newPassword123");

        assertEquals("newhash", user.getPasswordHash());
        assertEquals(8, user.getTokenVersion());
        verify(tokens).invalidateActiveForUser("u1");
        verify(devices).removeUserTokens("u1");
        verify(tokens, never()).save(any(PasswordResetToken.class));
    }

    @Test
    void unknownUserIsRejectedWithoutWrites() {
        when(users.findByEmail("nadie@test.com")).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.resetPassword("nadie@test.com", "123456", "newPassword123"));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(tokens, never()).save(any(PasswordResetToken.class));
        verify(devices, never()).removeUserTokens(any());
    }

    @Test
    void requestResetWithoutMailConfigFailsClosedWith503() {
        when(mail.isConfigured()).thenReturn(false);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.requestReset("ana@test.com"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatusCode());
        verify(users, never()).findByEmail(anyString());
        verify(tokens, never()).save(any(PasswordResetToken.class));
    }

    @Test
    void requestResetUnknownUserIsSilentWhenMailConfigured() {
        when(mail.isConfigured()).thenReturn(true);
        when(users.findByEmail("nadie@test.com")).thenReturn(Optional.empty());

        assertDoesNotThrow(() -> service.requestReset("nadie@test.com"));

        verify(mail, never()).sendPasswordResetCode(anyString(), anyString());
        verify(tokens, never()).save(any(PasswordResetToken.class));
    }

    @Test
    void requestResetGoogleAccountReturnsClearError() {
        when(mail.isConfigured()).thenReturn(true);
        User user = activeUser();
        user.setAuthProvider("GOOGLE");
        when(users.findByEmail("ana@test.com")).thenReturn(Optional.of(user));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.requestReset("ana@test.com"));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertTrue(ex.getReason().contains("Google"));
        verify(mail, never()).sendPasswordResetCode(anyString(), anyString());
        verify(tokens, never()).save(any(PasswordResetToken.class));
    }

    @Test
    void requestResetKnownLocalUserCreatesTokenAndSendsCode() {
        when(mail.isConfigured()).thenReturn(true);
        User user = activeUser();
        when(users.findByEmail("ana@test.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.encode(anyString())).thenReturn("hashcode");
        when(tokens.save(any(PasswordResetToken.class))).thenAnswer(i -> i.getArgument(0));

        assertDoesNotThrow(() -> service.requestReset("ana@test.com"));

        verify(tokens).save(any(PasswordResetToken.class));
        verify(mail).sendPasswordResetCode(eq("ana@test.com"), anyString());
    }
}
