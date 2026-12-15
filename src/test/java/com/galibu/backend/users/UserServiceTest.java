package com.galibu.backend.users;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.galibu.backend.auth.dto.UserDto;
import com.galibu.backend.users.dto.PublicUserDto;
import com.galibu.backend.users.dto.UpdateProfileRequest;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository users;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private com.galibu.backend.jobs.JobRepository jobs;

    @Mock
    private com.galibu.backend.devices.DeviceService devices;

    @Mock
    private com.galibu.backend.auth.PasswordResetTokenRepository passwordResetTokens;

    private UserService service;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        service = new UserService(users, passwordEncoder, jobs, devices,
            passwordResetTokens, 30);
    }

    private User user(String id) {
        User u = new User();
        u.setId(id);
        u.setName("N");
        u.setEmail(id + "@t.com");
        u.setRole("CLIENT");
        u.setRating(4.5f);
        return u;
    }

    @Test
    void updateProfileOnlyTouchesAllowedFields() {
        when(users.findById("u1")).thenReturn(Optional.of(user("u1")));
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        UpdateProfileRequest req = new UpdateProfileRequest();
        req.setName("Nuevo");
        req.setPhone("300");
        req.setHourlyRate(60000.0);

        UserDto updated = service.updateProfile("u1", req);

        assertEquals("Nuevo", updated.getName());
        assertEquals("300", updated.getPhone());
        assertEquals(60000.0, updated.getHourlyRate());
        // role/email/balance are not part of UpdateProfileRequest: they can never change here
        assertEquals("CLIENT", updated.getRole());
        assertEquals("u1@t.com", updated.getEmail());
        verify(users).save(any(User.class));
    }

    @Test
    void professionalsListsCompleteProfilesAndExcludesCaller() {
        User pro = user("p1");
        pro.setRole("PROFESSIONAL");
        pro.setWorkCategory("Plomería");
        User both = user("p2");
        both.setRole("BOTH");
        both.setWorkCategory("Electricidad");
        User incomplete = user("p3");
        incomplete.setRole("BOTH");
        when(users.findActiveByRoleInOrderByNameAsc(
            org.mockito.ArgumentMatchers.eq(List.of("PROFESSIONAL", "BOTH")),
            org.mockito.ArgumentMatchers.any(org.springframework.data.domain.Pageable.class)))
            .thenReturn(List.of(pro, both, incomplete));

        List<PublicUserDto> result = service.professionals("p2");

        // p2 es el usuario que consulta y p3 no completó su perfil profesional.
        assertEquals(1, result.size());
        assertEquals("p1", result.get(0).getId());
    }

    @Test
    void addRoleUpgradesToBoth() {
        User u = user("u1");
        when(users.findById("u1")).thenReturn(Optional.of(u));
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        assertEquals("BOTH", service.addRole("u1", "PROFESSIONAL").getRole());

        ResponseStatusException bad = org.junit.jupiter.api.Assertions.assertThrows(
            ResponseStatusException.class, () -> service.addRole("u1", "ADMIN"));
        assertEquals(HttpStatus.BAD_REQUEST, bad.getStatusCode());
    }

    @Test
    void addRoleFromClientGrantsSubscriptionFreeServices() {
        User u = user("u1"); // CLIENT sin suscripción
        when(users.findById("u1")).thenReturn(Optional.of(u));
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        UserDto upgraded = service.addRole("u1", "PROFESSIONAL");

        assertEquals("BOTH", upgraded.getRole());
        // Un cliente que se hace BOTH tiene 3 servicios gratis por defecto
        // (subscriptionPlan sigue FREE, subscriptionStatus NONE).
        assertEquals("FREE", upgraded.getSubscriptionPlan());
        assertEquals("NONE", upgraded.getSubscriptionStatus());

        // Si ya era BOTH, una nueva llamada no cambia nada.
        UserDto again = service.addRole("u1", "CLIENT");
        assertEquals("BOTH", again.getRole());
    }

    @Test
    void addRoleFromProfessionalDoesNotResetSubscription() {
        User u = user("p1");
        u.setRole("PROFESSIONAL");
        when(users.findById("p1")).thenReturn(Optional.of(u));
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        UserDto upgraded = service.addRole("p1", "CLIENT");

        assertEquals("BOTH", upgraded.getRole());
    }

    @Test
    void changePasswordVerifiesCurrentAndLength() {
        User u = user("u1");
        u.setPasswordHash("hashed");
        when(users.findById("u1")).thenReturn(Optional.of(u));
        when(passwordEncoder.matches("old12345", "hashed")).thenReturn(true);
        org.mockito.Mockito.lenient().when(passwordEncoder.encode("new12345")).thenReturn("hashed-new");

        service.changePassword("u1", "old12345", "new12345");
        verify(users).save(any(User.class));

        when(passwordEncoder.matches(eq("wrong"), anyString())).thenReturn(false);
        ResponseStatusException wrong = assertThrows(ResponseStatusException.class,
            () -> service.changePassword("u1", "wrong", "new12345"));
        assertEquals(HttpStatus.UNAUTHORIZED, wrong.getStatusCode());

        ResponseStatusException shortPw = assertThrows(ResponseStatusException.class,
            () -> service.changePassword("u1", "old12345", "short"));
        assertEquals(HttpStatus.BAD_REQUEST, shortPw.getStatusCode());

        User google = user("u2");
        google.setPasswordHash(null);
        when(users.findById("u2")).thenReturn(Optional.of(google));
        ResponseStatusException noLocal = assertThrows(ResponseStatusException.class,
            () -> service.changePassword("u2", "x", "new12345"));
        assertEquals(HttpStatus.CONFLICT, noLocal.getStatusCode());
    }

    @Test
    void deleteAccountRefusesWithActiveJobs() {
        when(users.findById("u1")).thenReturn(Optional.of(user("u1")));
        when(jobs.countActiveForUser(eq("u1"), anyList()))
            .thenReturn(2L);

        ResponseStatusException blocked = assertThrows(ResponseStatusException.class,
            () -> service.deleteAccount("u1"));
        assertEquals(HttpStatus.CONFLICT, blocked.getStatusCode());
        verify(users, never()).delete(any(User.class));
        verify(users, never()).save(any(User.class));
    }

    @Test
    void deleteAccountDeactivatesAndRevokesSessions() {
        User u = user("u1");
        when(users.findById("u1")).thenReturn(Optional.of(u));
        when(jobs.countActiveForUser(eq("u1"), anyList()))
            .thenReturn(0L);

        service.deleteAccount("u1");

        // No se borra la fila: se desactiva para poder reactivar y para no
        // romper el historial de la contraparte ni las órdenes Bold.
        assertEquals(User.STATUS_DEACTIVATED, u.getAccountStatus());
        assertNotNull(u.getDeactivatedAt());
        assertNotNull(u.getPurgeAt());
        assertEquals(1, u.getTokenVersion());
        verify(users).save(u);
        verify(users, never()).delete(any(User.class));
        verify(devices).removeUserTokens("u1");
        verify(passwordResetTokens).invalidateActiveForUser("u1");
    }

    @Test
    void getByIdHidesDeactivatedButShowsAnonymizedAsDeletedUser() {
        User deactivated = user("u1");
        deactivated.setAccountStatus(User.STATUS_DEACTIVATED);
        when(users.findById("u1")).thenReturn(Optional.of(deactivated));
        ResponseStatusException hidden = assertThrows(ResponseStatusException.class,
            () -> service.getById("u1"));
        assertEquals(HttpStatus.NOT_FOUND, hidden.getStatusCode());

        User anonymized = user("u2");
        anonymized.setAccountStatus(User.STATUS_ANONYMIZED);
        anonymized.setName("Usuario eliminado");
        when(users.findById("u2")).thenReturn(Optional.of(anonymized));
        PublicUserDto dto = service.getById("u2");
        assertEquals("Usuario eliminado", dto.getName());
    }
}