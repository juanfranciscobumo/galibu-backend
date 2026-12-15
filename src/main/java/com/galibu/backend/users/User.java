package com.galibu.backend.users;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class User {

    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_DEACTIVATED = "DEACTIVATED";
    public static final String STATUS_ANONYMIZED = "ANONYMIZED";
    public static final String STATUS_BLOCKED = "BLOCKED";

    @Id
    @Column(length = 64)
    private String id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 160, unique = true)
    private String email;

    @Column(length = 40)
    private String phone;

    @Column(nullable = false, length = 20)
    private String role;

    @Column(name = "is_verified", nullable = false)
    private boolean verified = true;

    @Column(nullable = false)
    private float rating = 5.0f;

    @Column(name = "completed_jobs", nullable = false)
    private int completedJobs = 0;

    @Column(nullable = false)
    private double balance = 0.0;

    /** Plan de suscripción del profesional: FREE o PRO. */
    @Column(name = "subscription_plan", nullable = false, length = 20)
    private String subscriptionPlan = "FREE";

    /** NONE, ACTIVE, CANCELLED o EXPIRED. */
    @Column(name = "subscription_status", nullable = false, length = 20)
    private String subscriptionStatus = "NONE";

    /** Fin del acceso Pro. Null cuando nunca se ha suscrito. */
    @Column(name = "subscription_expires_at")
    private Long subscriptionExpiresAt;

    @Column(name = "document_type", length = 60)
    private String documentType;

    @Column(name = "document_photo_url", columnDefinition = "TEXT")
    private String documentPhotoUrl;

    @Column(name = "work_category", length = 80)
    private String workCategory;

    @Column(name = "verification_status", nullable = false, length = 20)
    private String verificationStatus = "VERIFIED";

    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    @Column(name = "auth_provider", nullable = false, length = 10)
    private String authProvider = "LOCAL";

    @Column(name = "profile_photo_url", columnDefinition = "TEXT")
    private String profilePhotoUrl;

    @Column(length = 80)
    private String department;

    @Column(length = 80)
    private String municipality;

    @Column(length = 255)
    private String address;

    @Column(name = "work_photos", columnDefinition = "LONGTEXT")
    private String workPhotos;

    @Column(name = "work_description", columnDefinition = "TEXT")
    private String workDescription;

    @Column(name = "hourly_rate")
    private Double hourlyRate;

    @Column(name = "accepted_terms", nullable = false)
    private boolean acceptedTerms = false;

    @Column(name = "token_version", nullable = false)
    private int tokenVersion = 0;

    /** jti del refresh token vigente (rotación con detección de reúso). */
    @Column(name = "current_refresh_jti", length = 64)
    private String currentRefreshJti;

    /** ACTIVE, DEACTIVATED o ANONYMIZED. */
    @Column(name = "account_status", nullable = false, length = 20)
    private String accountStatus = STATUS_ACTIVE;

    /** Momento en que el usuario solicitó eliminar la cuenta. */
    @Column(name = "deactivated_at")
    private Long deactivatedAt;

    /** Momento a partir del cual la cuenta se anonimiza definitivamente. */
    @Column(name = "purge_at")
    private Long purgeAt;

    /** Momento en que se suprimieron los datos personales. */
    @Column(name = "anonymized_at")
    private Long anonymizedAt;

    /** Bloqueo administrativo del profesional (monitor): no puede tomar servicios. */
    @Column(name = "professional_blocked", nullable = false)
    private boolean professionalBlocked = false;

    /** Cuándo se bloqueó la cuenta (estado BLOCKED) y por qué. */
    @Column(name = "blocked_at")
    private Long blockedAt;

    @Column(name = "blocked_reason", length = 255)
    private String blockedReason;

    /** Precio especial de suscripción para este usuario (null = usa el global). */
    @Column(name = "custom_monthly_price")
    private Double customMonthlyPrice;

    @Column(name = "custom_yearly_price")
    private Double customYearlyPrice;

    @Column(name = "created_at", nullable = false)
    private long createdAt;

    @Column(name = "updated_at", nullable = false)
    private long updatedAt;

    @PrePersist
    void onCreate() {
        long now = System.currentTimeMillis();
        if (createdAt == 0) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = System.currentTimeMillis();
    }

    public boolean isActive() {
        return STATUS_ACTIVE.equals(accountStatus);
    }

    public boolean isDeactivated() {
        return STATUS_DEACTIVATED.equals(accountStatus);
    }

    public boolean isAnonymized() {
        return STATUS_ANONYMIZED.equals(accountStatus);
    }

    public boolean isBlocked() {
        return STATUS_BLOCKED.equals(accountStatus);
    }
}
