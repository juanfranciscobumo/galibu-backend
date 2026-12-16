package com.galibu.backend.users;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.galibu.backend.auth.PasswordResetTokenRepository;
import com.galibu.backend.chat.ChatMessageRepository;
import com.galibu.backend.devices.DeviceService;
import com.galibu.backend.jobs.JobRepository;
import com.galibu.backend.ratings.RatingRepository;
import com.galibu.backend.storage.FirebaseStorageService;
import com.galibu.backend.support.SupportConversation;
import com.galibu.backend.support.SupportConversationRepository;
import com.galibu.backend.support.SupportMessageRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AccountAnonymizationServiceTest {

    @Mock
    private UserRepository users;
    @Mock
    private JobRepository jobs;
    @Mock
    private RatingRepository ratings;
    @Mock
    private ChatMessageRepository chatMessages;
    @Mock
    private SupportConversationRepository supportConversations;
    @Mock
    private SupportMessageRepository supportMessages;
    @Mock
    private DeviceService devices;
    @Mock
    private PasswordResetTokenRepository passwordResetTokens;
    @Mock
    private FirebaseStorageService storage;

    @InjectMocks
    private AccountAnonymizationService service;

    private User deactivatedUser() {
        User user = new User();
        user.setId("u1");
        user.setName("Ana");
        user.setEmail("ana@test.com");
        user.setPhone("3001234567");
        user.setDocumentType("CC");
        user.setDocumentPhotoUrl("https://x/doc.jpg");
        user.setProfilePhotoUrl("https://x/avatar.jpg");
        user.setWorkPhotos("[\"https://x/work.jpg\"]");
        user.setAddress("Calle 1");
        user.setDepartment("Antioquia");
        user.setMunicipality("Medellín");
        user.setWorkCategory("Plomería");
        user.setWorkDescription("Descripción");
        user.setHourlyRate(50000.0);
        user.setPasswordHash("hash");
        user.setAuthProvider("LOCAL");
        user.setAccountStatus(User.STATUS_DEACTIVATED);
        user.setPurgeAt(System.currentTimeMillis() - 1_000L);
        return user;
    }

    @Test
    void anonymizesPiiButKeepsJobHistoryAndFinancialReferences() {
        User user = deactivatedUser();
        SupportConversation conversation = new SupportConversation();
        conversation.setId("c1");
        conversation.setUserId("u1");
        SupportConversation suggestion = new SupportConversation();
        suggestion.setId("c2");
        suggestion.setUserId("u1");
        suggestion.setKind(SupportConversation.KIND_SUGGESTION);
        when(users.findById("u1")).thenReturn(Optional.of(user));
        when(users.save(any(User.class))).thenAnswer(i -> i.getArgument(0));
        // Soporte y sugerencias: ambas conversaciones se borran al anonimizar.
        when(supportConversations.findAllByUserId("u1"))
            .thenReturn(java.util.List.of(conversation, suggestion));

        assertTrue(service.anonymize("u1"));

        assertEquals(User.STATUS_ANONYMIZED, user.getAccountStatus());
        assertEquals("Usuario eliminado", user.getName());
        assertTrue(user.getEmail().startsWith("deleted+u1@"));
        assertNull(user.getPhone());
        assertNull(user.getDocumentPhotoUrl());
        assertNull(user.getProfilePhotoUrl());
        assertNull(user.getWorkPhotos());
        assertNull(user.getAddress());
        assertNull(user.getWorkCategory());
        assertNull(user.getPasswordHash());
        assertEquals("EXPIRED", user.getSubscriptionStatus());

        // El job se conserva, solo se anonimiza; la contraparte no pierde su historial.
        verify(jobs).anonymizeAsClient("u1", "Usuario eliminado");
        verify(jobs).anonymizeAsProfessional("u1", "Usuario eliminado");
        verify(ratings).anonymizeCommentsForUser("u1");
        verify(chatMessages).anonymizeSenderName("u1", "Usuario eliminado");
        verify(supportMessages).deleteByConversationId("c1");
        verify(supportMessages).deleteByConversationId("c2");
        verify(supportConversations).delete(conversation);
        verify(supportConversations).delete(suggestion);
        verify(storage).deleteUserObjects("u1");
        verify(users, never()).delete(any(User.class));
    }

    @Test
    void doesNothingBeforeGracePeriodEnds() {
        User user = deactivatedUser();
        user.setPurgeAt(System.currentTimeMillis() + 86_400_000L);
        when(users.findById("u1")).thenReturn(Optional.of(user));

        assertFalse(service.anonymize("u1"));

        assertEquals(User.STATUS_DEACTIVATED, user.getAccountStatus());
        verify(users, never()).save(any(User.class));
        verify(storage, never()).deleteUserObjects(any());
    }

    @Test
    void doesNothingIfAlreadyAnonymized() {
        User user = deactivatedUser();
        user.setAccountStatus(User.STATUS_ANONYMIZED);
        when(users.findById("u1")).thenReturn(Optional.of(user));

        assertFalse(service.anonymize("u1"));

        verify(users, never()).save(any(User.class));
    }
}
