package com.galibu.backend.chat;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

import com.galibu.backend.jobs.Job;
import com.galibu.backend.jobs.JobRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class TypingServiceTest {

    @Mock
    private JobRepository jobs;

    private TypingService service() { return new TypingService(jobs); }

    private Job job() {
        Job job = new Job();
        job.setId("j1");
        job.setClientId("client");
        job.setProfessionalId("pro");
        return job;
    }

    @Test
    void participantsCanShareTypingButNotReadForbiddenJobs() {
        when(jobs.findById("j1")).thenReturn(Optional.of(job()));
        TypingService service = service();
        service.setTyping("client", "j1", true);
        assertEquals(java.util.Map.of("client", true), service.typing("pro", "j1"));
        service.setTyping("client", "j1", false);
        assertTrue(service.typing("pro", "j1").isEmpty());
    }

    @Test
    void nonParticipantCannotReadOrWriteTyping() {
        when(jobs.findById("j1")).thenReturn(Optional.of(job()));
        TypingService service = service();
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> service.setTyping("other", "j1", true));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }
}
