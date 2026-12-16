package com.galibu.backend.support.dto;

import com.galibu.backend.support.SupportConversation;

/** Fila del listado de conversaciones del dashboard de monitoreo. */
public record SupportConversationSummaryDto(
    String id,
    String userId,
    String userName,
    String userEmail,
    String userRole,
    String kind,
    String status,
    String lastMessage,
    long lastMessageAt,
    int unreadForMonitor
) {
    public static SupportConversationSummaryDto from(SupportConversation conversation) {
        return new SupportConversationSummaryDto(
            conversation.getId(),
            conversation.getUserId(),
            conversation.getUserName(),
            conversation.getUserEmail(),
            conversation.getUserRole(),
            conversation.getKind(),
            conversation.getStatus(),
            conversation.getLastMessage(),
            conversation.getLastMessageAt(),
            conversation.getUnreadForMonitor()
        );
    }
}
