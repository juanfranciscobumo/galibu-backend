package com.galibu.backend.support.dto;

import com.galibu.backend.support.SupportMessage;

public record SupportMessageDto(
    String id,
    String senderType,
    String senderName,
    String text,
    long createdAt
) {
    public static SupportMessageDto from(SupportMessage message) {
        return new SupportMessageDto(
            message.getId(),
            message.getSenderType(),
            message.getSenderName(),
            message.getText(),
            message.getCreatedAt()
        );
    }
}
