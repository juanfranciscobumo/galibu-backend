package com.galibu.backend.support;

import com.galibu.backend.notifications.NotificationService;
import com.galibu.backend.support.dto.SendSupportMessageRequest;
import com.galibu.backend.support.dto.SupportConversationDto;
import com.galibu.backend.support.dto.SupportConversationSummaryDto;
import com.galibu.backend.support.dto.SupportMessageDto;
import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Chat de soporte y buzón de sugerencias: el usuario escribe desde la app y
 * el equipo de Bues App responde desde el dashboard de monitoreo. Una
 * conversación por usuario y tipo (SUPPORT o SUGGESTION).
 */
@Service
public class SupportService {

    private static final Logger log = LoggerFactory.getLogger(SupportService.class);
    private static final int PREVIEW_MAX = 120;

    private final SupportConversationRepository conversations;
    private final SupportMessageRepository messages;
    private final UserRepository users;
    private final NotificationService notifications;

    public SupportService(
        SupportConversationRepository conversations,
        SupportMessageRepository messages,
        UserRepository users,
        NotificationService notifications
    ) {
        this.conversations = conversations;
        this.messages = messages;
        this.users = users;
        this.notifications = notifications;
    }

    /** Devuelve la conversación de soporte del usuario, creándola en el primer contacto. */
    @Transactional
    public SupportConversation getOrCreate(String userId) {
        return getOrCreate(userId, SupportConversation.KIND_SUPPORT);
    }

    /** Devuelve la conversación del usuario para el tipo dado, creándola en el primer contacto. */
    @Transactional
    public SupportConversation getOrCreate(String userId, String kindRaw) {
        String kind = normalizeKind(kindRaw);
        var existing = conversations.findByUserIdAndKind(userId, kind);
        if (existing.isPresent()) {
            return existing.get();
        }
        User user = users.findById(userId).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no existe"));
        SupportConversation conversation = new SupportConversation();
        conversation.setUserId(userId);
        conversation.setKind(kind);
        conversation.setUserName(user.getName() == null ? "" : user.getName());
        conversation.setUserEmail(user.getEmail() == null ? "" : user.getEmail());
        conversation.setUserRole(user.getRole() == null ? "" : user.getRole());
        conversation.setStatus("OPEN");
        try {
            return conversations.saveAndFlush(conversation);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            // Carrera: otra sesión creó la conversación primero; el cliente
            // reintenta y la encuentra existente.
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Ya existe una conversación de soporte para este usuario");
        }
    }

    /** Conversación de soporte completa para la app. Marca como leídos los mensajes de soporte. */
    @Transactional
    public SupportConversationDto conversationForUser(String userId) {
        return conversationForUser(userId, SupportConversation.KIND_SUPPORT);
    }

    /** Conversación del tipo dado para la app. Marca leídos los mensajes del equipo. */
    @Transactional
    public SupportConversationDto conversationForUser(String userId, String kind) {
        SupportConversation conversation = getOrCreate(userId, kind);
        if (conversation.getUnreadForUser() > 0) {
            conversation.setUnreadForUser(0);
            conversations.save(conversation);
        }
        return SupportConversationDto.from(conversation, messagesFor(conversation.getId()));
    }

    /** Envía un mensaje del usuario al chat de soporte. */
    @Transactional
    public SupportMessageDto sendFromUser(String userId, SendSupportMessageRequest request) {
        return sendFromUser(userId, SupportConversation.KIND_SUPPORT, request);
    }

    /** Envía un mensaje del usuario al hilo del tipo dado (soporte o sugerencias). */
    @Transactional
    public SupportMessageDto sendFromUser(
        String userId, String kind, SendSupportMessageRequest request
    ) {
        String text = normalize(request == null ? null : request.text());
        SupportConversation conversation = getOrCreate(userId, kind);
        SupportMessage saved = saveMessage(
            conversation, SupportMessage.SENDER_USER, conversation.getUserName(), text);
        conversation.setLastMessage(preview(text));
        conversation.setLastMessageAt(saved.getCreatedAt());
        conversation.setUnreadForMonitor(conversation.getUnreadForMonitor() + 1);
        conversation.setUnreadForUser(0);
        conversations.save(conversation);
        return SupportMessageDto.from(saved);
    }

    /** Listado para el dashboard de monitoreo, de la conversación más reciente a la más antigua. */
    @Transactional(readOnly = true)
    public List<SupportConversationSummaryDto> listForMonitor() {
        return conversations.findAllByOrderByLastMessageAtDesc().stream()
            .map(SupportConversationSummaryDto::from)
            .toList();
    }

    /** Conversación completa para el monitor. Marca como leídos los mensajes del usuario. */
    @Transactional
    public SupportConversationDto conversationForMonitor(String conversationId) {
        SupportConversation conversation = find(conversationId);
        if (conversation.getUnreadForMonitor() > 0) {
            conversation.setUnreadForMonitor(0);
            conversations.save(conversation);
        }
        return SupportConversationDto.from(conversation, messagesFor(conversation.getId()));
    }

    /** Respuesta del equipo de soporte; además envía un push al usuario. */
    @Transactional
    public SupportMessageDto replyFromMonitor(String conversationId, SendSupportMessageRequest request) {
        String text = normalize(request == null ? null : request.text());
        SupportConversation conversation = find(conversationId);
        boolean suggestion = SupportConversation.KIND_SUGGESTION.equals(conversation.getKind());
        SupportMessage saved = saveMessage(
            conversation, SupportMessage.SENDER_MONITOR,
            suggestion ? "Bues App" : "Soporte Bues App", text);
        conversation.setLastMessage(preview(text));
        conversation.setLastMessageAt(saved.getCreatedAt());
        conversation.setUnreadForUser(conversation.getUnreadForUser() + 1);
        conversation.setUnreadForMonitor(0);
        conversations.save(conversation);

        try {
            notifications.notifyUser(
                conversation.getUserId(),
                suggestion ? "Respuesta a tu sugerencia" : "Soporte Bues App",
                preview(text),
                null
            );
        } catch (Exception ex) {
            // El mensaje ya quedó guardado; una push fallida no debe romper el chat.
            log.warn("[SUPPORT] no se pudo notificar al usuario por push: {}", ex.getClass().getSimpleName());
        }
        return SupportMessageDto.from(saved);
    }

    /** Total de mensajes de usuarios pendientes de leer en el monitor. */
    @Transactional(readOnly = true)
    public long unreadForMonitor() {
        return conversations.sumUnreadForMonitor();
    }

    private SupportConversation find(String conversationId) {
        return conversations.findById(conversationId).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversación de soporte no existe"));
    }

    private List<SupportMessage> messagesFor(String conversationId) {
        return messages.findByConversationIdOrderByCreatedAtAsc(conversationId);
    }

    private SupportMessage saveMessage(
        SupportConversation conversation, String senderType, String senderName, String text
    ) {
        SupportMessage message = new SupportMessage();
        message.setConversationId(conversation.getId());
        message.setSenderType(senderType);
        message.setSenderName(senderName == null ? "" : senderName);
        message.setText(text);
        return messages.save(message);
    }

    private static String normalizeKind(String raw) {
        String kind = raw == null || raw.isBlank()
            ? SupportConversation.KIND_SUPPORT
            : raw.trim().toUpperCase(java.util.Locale.ROOT);
        if (!SupportConversation.KIND_SUPPORT.equals(kind)
            && !SupportConversation.KIND_SUGGESTION.equals(kind)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo de conversación no válido");
        }
        return kind;
    }

    private static String normalize(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El mensaje no puede estar vacío");
        }
        if (text.length() > 2000) {
            text = text.substring(0, 2000);
        }
        return text;
    }

    private static String preview(String text) {
        if (text.length() <= PREVIEW_MAX) {
            return text;
        }
        return text.substring(0, PREVIEW_MAX - 1) + "…";
    }
}
