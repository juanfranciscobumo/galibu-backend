package com.galibu.backend.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.galibu.backend.notifications.NotificationService;
import com.galibu.backend.support.dto.SendSupportMessageRequest;
import com.galibu.backend.users.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class SupportServiceTest {

    @Mock
    private SupportConversationRepository conversations;

    @Mock
    private SupportMessageRepository messages;

    @Mock
    private UserRepository users;

    @Mock
    private NotificationService notifications;

    @InjectMocks
    private SupportService service;

    private SupportConversation conversation() {
        SupportConversation conversation = new SupportConversation();
        conversation.setId("conv-1");
        conversation.setUserId("user-1");
        conversation.setUserName("Ana");
        conversation.setUserEmail("ana@example.com");
        conversation.setUserRole("CLIENT");
        conversation.setStatus("OPEN");
        return conversation;
    }

    @Test
    void userMessageIncrementsMonitorUnread() {
        SupportConversation conversation = conversation();
        when(conversations.findByUserIdAndKind("user-1", SupportConversation.KIND_SUPPORT))
            .thenReturn(Optional.of(conversation));
        when(messages.save(any(SupportMessage.class))).thenAnswer(call -> call.getArgument(0));

        var dto = service.sendFromUser("user-1", new SendSupportMessageRequest("Hola, necesito ayuda"));

        assertEquals(SupportMessage.SENDER_USER, dto.senderType());
        assertEquals(1, conversation.getUnreadForMonitor());
        assertEquals(0, conversation.getUnreadForUser());
        assertEquals("Hola, necesito ayuda", conversation.getLastMessage());
        verify(conversations).save(conversation);
        verify(notifications, never()).notifyUser(anyString(), anyString(), anyString(), any());
    }

    @Test
    void monitorReplyIncrementsUserUnreadAndSendsPush() {
        SupportConversation conversation = conversation();
        when(conversations.findById("conv-1")).thenReturn(Optional.of(conversation));
        when(messages.save(any(SupportMessage.class))).thenAnswer(call -> call.getArgument(0));

        var dto = service.replyFromMonitor("conv-1", new SendSupportMessageRequest("Ya lo revisamos"));

        assertEquals(SupportMessage.SENDER_MONITOR, dto.senderType());
        assertEquals(1, conversation.getUnreadForUser());
        assertEquals(0, conversation.getUnreadForMonitor());
        assertEquals("Ya lo revisamos", conversation.getLastMessage());
        verify(notifications).notifyUser(eq("user-1"), eq("Soporte Bues App"), eq("Ya lo revisamos"), isNull());
    }

    @Test
    void openingConversationClearsUserUnread() {
        SupportConversation conversation = conversation();
        conversation.setUnreadForUser(3);
        when(conversations.findByUserIdAndKind("user-1", SupportConversation.KIND_SUPPORT))
            .thenReturn(Optional.of(conversation));
        when(messages.findByConversationIdOrderByCreatedAtAsc("conv-1")).thenReturn(java.util.List.of());

        var dto = service.conversationForUser("user-1");

        assertEquals(0, dto.unreadForUser());
        assertEquals(0, conversation.getUnreadForUser());
        verify(conversations).save(conversation);
    }

    @Test
    void suggestionMessageUsesSeparateSuggestionConversation() {
        SupportConversation suggestion = conversation();
        suggestion.setId("conv-sug");
        suggestion.setKind(SupportConversation.KIND_SUGGESTION);
        when(conversations.findByUserIdAndKind("user-1", SupportConversation.KIND_SUGGESTION))
            .thenReturn(Optional.of(suggestion));
        when(messages.save(any(SupportMessage.class))).thenAnswer(call -> call.getArgument(0));

        var dto = service.sendFromUser(
            "user-1", SupportConversation.KIND_SUGGESTION,
            new SendSupportMessageRequest("Sería útil agregar pagos con PSE"));

        assertEquals(SupportMessage.SENDER_USER, dto.senderType());
        assertEquals(SupportConversation.KIND_SUGGESTION, suggestion.getKind());
        assertEquals(1, suggestion.getUnreadForMonitor());
        assertEquals("Sería útil agregar pagos con PSE", suggestion.getLastMessage());
        // Nunca toca la conversación de soporte del mismo usuario.
        verify(conversations, never()).findByUserIdAndKind("user-1", SupportConversation.KIND_SUPPORT);
    }

    @Test
    void firstSuggestionCreatesSuggestionConversationForUser() {
        com.galibu.backend.users.User user = new com.galibu.backend.users.User();
        user.setId("user-9");
        user.setName("Luz");
        user.setEmail("luz@example.com");
        user.setRole("PROFESSIONAL");
        when(conversations.findByUserIdAndKind("user-9", SupportConversation.KIND_SUGGESTION))
            .thenReturn(Optional.empty());
        when(users.findById("user-9")).thenReturn(Optional.of(user));
        when(conversations.saveAndFlush(any(SupportConversation.class)))
            .thenAnswer(call -> call.getArgument(0));

        SupportConversation created = service.getOrCreate("user-9", SupportConversation.KIND_SUGGESTION);

        assertEquals("user-9", created.getUserId());
        assertEquals(SupportConversation.KIND_SUGGESTION, created.getKind());
        assertEquals("Luz", created.getUserName());
        assertEquals("luz@example.com", created.getUserEmail());
    }

    @Test
    void monitorReplyToSuggestionPushesSuggestionTitle() {
        SupportConversation suggestion = conversation();
        suggestion.setId("conv-sug");
        suggestion.setKind(SupportConversation.KIND_SUGGESTION);
        when(conversations.findById("conv-sug")).thenReturn(Optional.of(suggestion));
        org.mockito.ArgumentCaptor<SupportMessage> savedMessage =
            org.mockito.ArgumentCaptor.forClass(SupportMessage.class);
        when(messages.save(any(SupportMessage.class))).thenAnswer(call -> call.getArgument(0));

        service.replyFromMonitor("conv-sug", new SendSupportMessageRequest("Gracias, lo tendremos en cuenta"));

        verify(messages).save(savedMessage.capture());
        assertEquals("Bues App", savedMessage.getValue().getSenderName());
        assertEquals(1, suggestion.getUnreadForUser());
        verify(notifications).notifyUser(
            eq("user-1"), eq("Respuesta a tu sugerencia"), eq("Gracias, lo tendremos en cuenta"), isNull());
    }

    @Test
    void blankMessageIsRejected() {
        assertThrows(ResponseStatusException.class, () ->
            service.sendFromUser("user-1", new SendSupportMessageRequest("   ")));
    }
}
