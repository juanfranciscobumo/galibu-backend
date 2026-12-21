package com.galibu.backend.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.galibu.backend.chat.dto.ChatMessageDto;
import com.galibu.backend.chat.dto.CreateChatMessageRequest;
import com.galibu.backend.jobs.Job;
import com.galibu.backend.jobs.JobRepository;
import com.galibu.backend.notifications.NotificationService;
import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class ChatServiceTest {

    private ChatMessageRepository messages;
    private NotificationService notifications;
    private Job job;
    private ChatService service;

    @BeforeEach
    void setUp() {
        messages = mock(ChatMessageRepository.class);
        JobRepository jobs = mock(JobRepository.class);
        UserRepository users = mock(UserRepository.class);
        notifications = mock(NotificationService.class);
        service = new ChatService(messages, jobs, users, notifications);

        job = new Job();
        job.setId("job-1");
        job.setClientId("user-1");
        job.setStatus("NEGOTIATING");
        when(jobs.findById("job-1")).thenReturn(Optional.of(job));
        User user = new User();
        user.setName("Usuario");
        when(users.findById("user-1")).thenReturn(Optional.of(user));
        when(messages.save(any(ChatMessage.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void rejectsMessagesOnClosedJobsWithoutChangingThem() {
        for (String status : new String[] {"COMPLETED", "CANCELLED", "CLOSED"}) {
            job.setStatus(status);
            assertThatThrownBy(() -> service.send("user-1", "job-1", new CreateChatMessageRequest("Hola", "text")))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex ->
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
            // Un mensaje jamás cambia el estado del trabajo.
            assertThat(job.getStatus()).isEqualTo(status);
        }
    }

    @Test
    void chatPushUsesChatKindAndIsNotAGeneralNotification() {
        job.setProfessionalId("pro-1");
        job.setStatus("ACCEPTED");

        service.send("user-1", "job-1", new CreateChatMessageRequest("Hola", "text"));

        // El otro participante recibe el push como CHAT; la app decide no
        // guardarlo en la campanita ni mostrarlo con la app abierta.
        verify(notifications).notifyChatUser(eq("pro-1"), eq("Nuevo mensaje"),
            eq("Usuario: Hola"), eq("job-1"));
    }

    @Test
    void sendingQuickReplyOnAcceptedJobDoesNotChangeStatusOrCloseIt() {
        job.setStatus("ACCEPTED");

        ChatMessageDto sent = service.send("user-1", "job-1",
            new CreateChatMessageRequest("Trabajo terminado con exito", "text"));

        assertThat(sent.getText()).isEqualTo("Trabajo terminado con exito");
        assertThat(job.getStatus()).isEqualTo("ACCEPTED");
    }

    @Test
    void acceptsImageUploadedByBackendForSameConversation() {
        String url = "https://firebasestorage.googleapis.com/v0/b/bucket/o/chat_images%2Fjob-1_message-1.png?alt=media&token=x";

        com.galibu.backend.chat.dto.ChatMessageDto accepted =
            service.send("user-1", "job-1", new CreateChatMessageRequest(url, "image"));

        assertThat(accepted.getType()).isEqualTo("image");
        assertThat(accepted.getText()).isEqualTo(url);
    }

    @Test
    void rejectsOriginalLocalBase64HttpAndCrossConversationImages() {
        String[] rejected = {
            "data:image/jpeg;base64,AAAA",
            "content://media/1",
            "file:///tmp/a.jpg",
            "http://evil.example/a.jpg",
            "https://evil.example/a.jpg",
            "https://firebasestorage.googleapis.com/v0/b/bucket/o/chat_images%2Fjob-1_message-1.png?alt=media&token=x".replace("job-1_message-1", "other-job_message-1")
        };
        for (String url : rejected) {
            assertThatThrownBy(() -> service.send("user-1", "job-1", new CreateChatMessageRequest(url, "image")))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex ->
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
    }
}
