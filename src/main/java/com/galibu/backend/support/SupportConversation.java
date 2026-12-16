package com.galibu.backend.support;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Hilo de un usuario con el equipo de Bues App. Una conversación por usuario y
 * tipo: el chat de ayuda (SUPPORT) y el buzón de sugerencias (SUGGESTION)
 * comparten mensajes, no-leídos y respuestas desde el monitor.
 */
@Entity
@Table(
    name = "support_conversations",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_support_conversations_user_kind",
        columnNames = {"user_id", "kind"}
    )
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SupportConversation {

    /** Chat de ayuda («Ayuda y soporte» en la app). */
    public static final String KIND_SUPPORT = "SUPPORT";

    /** Buzón de sugerencias («Sugerencias» en la app). */
    public static final String KIND_SUGGESTION = "SUGGESTION";

    @Id
    @Column(length = 64)
    private String id;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "kind", nullable = false, length = 20)
    private String kind = KIND_SUPPORT;

    @Column(name = "user_name", nullable = false, length = 120)
    private String userName = "";

    @Column(name = "user_email", nullable = false, length = 160)
    private String userEmail = "";

    @Column(name = "user_role", nullable = false, length = 20)
    private String userRole = "";

    @Column(nullable = false, length = 20)
    private String status = "OPEN";

    @Column(name = "last_message", nullable = false, length = 255)
    private String lastMessage = "";

    @Column(name = "last_message_at", nullable = false)
    private long lastMessageAt = 0L;

    @Column(name = "unread_for_monitor", nullable = false)
    private int unreadForMonitor = 0;

    @Column(name = "unread_for_user", nullable = false)
    private int unreadForUser = 0;

    @Column(name = "created_at", nullable = false)
    private long createdAt;

    @Column(name = "updated_at", nullable = false)
    private long updatedAt;

    @PrePersist
    void onCreate() {
        long now = System.currentTimeMillis();
        if (id == null || id.isBlank()) {
            id = java.util.UUID.randomUUID().toString();
        }
        if (createdAt == 0L) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = System.currentTimeMillis();
    }
}
