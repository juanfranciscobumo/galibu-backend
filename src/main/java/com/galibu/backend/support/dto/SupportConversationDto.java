package com.galibu.backend.support.dto;

import com.galibu.backend.support.SupportConversation;
import com.galibu.backend.support.SupportMessage;
import java.util.List;

/** Conversación completa (datos del usuario + mensajes) para la app. */
public record SupportConversationDto(
    String id,
    String userId,
    String userName,
    String userEmail,
    String userRole,
    String kind,
    String status,
    String lastMessage,
    long lastMessageAt,
    int unreadForUser,
    int unreadForMonitor,
    List<SupportMessageDto> messages
) {
    public static SupportConversationDto from(
        SupportConversation conversation,
        List<SupportMessage> messages
    ) {
        return new SupportConversationDto(
            conversation.getId(),
            conversation.getUserId(),
            conversation.getUserName(),
            conversation.getUserEmail(),
            conversation.getUserRole(),
            conversation.getKind(),
            conversation.getStatus(),
            conversation.getLastMessage(),
            conversation.getLastMessageAt(),
            conversation.getUnreadForUser(),
            conversation.getUnreadForMonitor(),
            messages.stream().map(SupportMessageDto::from).toList()
        );
    }
}
