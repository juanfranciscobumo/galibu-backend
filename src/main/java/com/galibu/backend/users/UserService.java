package com.galibu.backend.users;

import com.galibu.backend.devices.DeviceService;

import com.galibu.backend.common.PhotoUrlValidator;
import com.galibu.backend.common.TextUtils;
import com.galibu.backend.auth.PasswordResetTokenRepository;
import com.galibu.backend.auth.dto.UserDto;
import com.galibu.backend.jobs.JobRepository;
import com.galibu.backend.users.dto.PublicUserDto;
import com.galibu.backend.users.dto.UpdateProfileRequest;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserService {

    /** Estados de un trabajo que siguen "en curso" y por tanto bloquean la eliminación. */
    private static final List<String> ACTIVE_JOB_STATUSES =
        List.of("OPEN", "NEGOTIATING", "ACCEPTED", "IN_PROGRESS");

    private static final long DAY_MS = 24L * 60L * 60L * 1000L;

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JobRepository jobs;
    private final DeviceService devices;
    private final PasswordResetTokenRepository passwordResetTokens;
    private final long deletionGraceDays;

    public UserService(
        UserRepository users,
        PasswordEncoder passwordEncoder,
        JobRepository jobs,
        DeviceService devices,
        PasswordResetTokenRepository passwordResetTokens,
        @Value("${app.account.deletion-grace-days:30}") long deletionGraceDays
    ) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jobs = jobs;
        this.devices = devices;
        this.passwordResetTokens = passwordResetTokens;
        this.deletionGraceDays = Math.max(1L, deletionGraceDays);
    }

    @Transactional(readOnly = true)
    public UserDto me(String uid) {
        return UserDto.from(findActiveOr404(uid));
    }

    @Transactional(readOnly = true)
    public PublicUserDto getById(String id) {
        User user = findOr404(id);
        // Una cuenta desactivada no debe exponerse. Una anonimizada sí puede
        // mostrarse como "Usuario eliminado" para no romper jobs históricos.
        if (user.isDeactivated()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no existe");
        }
        return PublicUserDto.from(user);
    }

    @Transactional(readOnly = true)
    public List<PublicUserDto> professionals(String uid) {
        return professionals(uid, 200, 0);
    }

    @Transactional(readOnly = true)
    public List<PublicUserDto> professionals(String uid, int limit, int offset) {
        int safeLimit = Math.max(1, Math.min(limit, 500));
        int safeOffset = Math.max(0, offset);
        var pageable = org.springframework.data.domain.PageRequest.of(
            safeOffset / safeLimit, safeLimit);
        return users.findActiveByRoleInOrderByNameAsc(List.of("PROFESSIONAL", "BOTH"), pageable).stream()
            // El directorio no debe incluir al usuario que consulta (su perfil ya
            // está en su propia sesión) ni cuentas BOTH que nunca completaron el
            // perfil profesional (sin categoría).
            .filter(u -> uid == null || !uid.equals(u.getId()))
            .filter(u -> u.getWorkCategory() != null && !u.getWorkCategory().isBlank())
            .filter(u -> !u.isProfessionalBlocked())
            .map(PublicUserDto::from)
            .toList();
    }

    @Transactional
    public UserDto updateProfile(String uid, UpdateProfileRequest req) {
        User user = findActiveOr404(uid);
        PhotoUrlValidator.validateSingle(req.getProfilePhotoUrl(), "La foto de perfil");
        PhotoUrlValidator.validatePipeSeparated(req.getWorkPhotos(), "Las fotos de trabajos");
        if (req.getName() != null && !req.getName().isBlank()) {
            user.setName(TextUtils.capitalizeFirst(req.getName().trim()));
        }
        if (req.getPhone() != null) {
            user.setPhone(req.getPhone());
        }
        if (req.getProfilePhotoUrl() != null) {
            user.setProfilePhotoUrl(req.getProfilePhotoUrl());
        }
        if (req.getDepartment() != null) {
            user.setDepartment(TextUtils.capitalizeFirst(req.getDepartment()));
        }
        if (req.getMunicipality() != null) {
            user.setMunicipality(TextUtils.capitalizeFirst(req.getMunicipality()));
        }
        if (req.getAddress() != null) {
            user.setAddress(TextUtils.capitalizeFirst(req.getAddress()));
        }
        if (req.getWorkCategory() != null) {
            user.setWorkCategory(TextUtils.capitalizeFirst(req.getWorkCategory()));
        }
        if (req.getHourlyRate() != null) {
            user.setHourlyRate(req.getHourlyRate());
        }
        if (req.getWorkPhotos() != null) {
            user.setWorkPhotos(req.getWorkPhotos());
        }
        if (req.getWorkDescription() != null) {
            user.setWorkDescription(TextUtils.capitalizeFirst(req.getWorkDescription()));
        }
        return UserDto.from(users.save(user));
    }

    @Transactional
    public UserDto addRole(String uid, String role) {
        String upper = role == null ? "" : role.trim().toUpperCase();
        if (!"CLIENT".equals(upper) && !"PROFESSIONAL".equals(upper) && !"BOTH".equals(upper)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rol inválido (CLIENT, PROFESSIONAL o BOTH)");
        }
        User user = findActiveOr404(uid);
        if (!upper.equals(user.getRole())) {
            // Un cliente que activa su capacidad profesional no necesita plan
            // para empezar: sus primeros 3 servicios ya son gratis por defecto.
            user.setRole("BOTH");
            user = users.save(user);
        }
        return UserDto.from(user);
    }

    @Transactional
    public void changePassword(String uid, String currentPassword, String newPassword) {
        User user = findActiveOr404(uid);
        if (user.getPasswordHash() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Tu cuenta está vinculada a Google. Cambia tu contraseña desde tu cuenta de Google.");
        }
        if (newPassword == null || newPassword.length() < 8) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La nueva contraseña debe tener al menos 8 caracteres");
        }
        if (newPassword.length() > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La nueva contraseña no puede superar los 72 caracteres");
        }
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "La contraseña actual es incorrecta");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setTokenVersion(user.getTokenVersion() + 1);
        user.setCurrentRefreshJti(null);
        users.save(user);
        devices.removeUserTokens(uid);
    }

    /**
     * Solicita la eliminación de la cuenta. No borra la fila ni el historial:
     * la cuenta queda DEACTIVATED y puede reactivarse durante el periodo de
     * gracia. Pasado ese plazo, el job de purga anonimiza los datos personales
     * y conserva las referencias necesarias para la contraparte y la
     * contabilidad.
     */
    @Transactional
    public void deleteAccount(String uid) {
        User user = findActiveOr404(uid);
        long activeJobs = jobs.countActiveForUser(uid, ACTIVE_JOB_STATUSES);
        if (activeJobs > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Tienes solicitudes activas");
        }
        long now = System.currentTimeMillis();
        user.setAccountStatus(User.STATUS_DEACTIVATED);
        user.setDeactivatedAt(now);
        user.setPurgeAt(now + deletionGraceDays * DAY_MS);
        // Revocar access/refresh tokens vigentes.
        user.setTokenVersion(user.getTokenVersion() + 1);
        user.setCurrentRefreshJti(null);
        users.save(user);
        devices.removeUserTokens(uid);
        passwordResetTokens.invalidateActiveForUser(uid);
    }

    private User findActiveOr404(String uid) {
        User user = findOr404(uid);
        if (!user.isActive()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no existe");
        }
        return user;
    }

    private User findOr404(String uid) {
        return users.findById(uid).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no existe"));
    }
}
