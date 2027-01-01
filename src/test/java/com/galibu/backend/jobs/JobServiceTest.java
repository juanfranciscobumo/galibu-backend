package com.galibu.backend.jobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.galibu.backend.ratings.RatingService;
import com.galibu.backend.jobs.dto.CreateJobRequest;
import com.galibu.backend.jobs.dto.JobDto;
import com.galibu.backend.subscription.SubscriptionService;
import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class JobServiceTest {

    @Mock
    private JobRepository jobs;

    @Mock
    private UserRepository users;

    @Mock
    private RatingService ratingService;

    @Mock
    private SubscriptionService subscriptions;

    @Mock
    private com.galibu.backend.chat.ChatService chat;

    @Mock
    private com.galibu.backend.notifications.NotificationService notifications;

    @InjectMocks
    private JobService service;

    private User client(String id) {
        User u = new User();
        u.setId(id);
        u.setName("Cli");
        u.setEmail(id + "@t.com");
        u.setRole("CLIENT");
        return u;
    }

    private Job job(String id) {
        Job j = new Job();
        j.setId(id);
        j.setTitle("T");
        j.setStatus("OPEN");
        j.setClientId("client-1");
        j.setClientName("Cli");
        j.setBudgetMin(50000.0);
        return j;
    }

    @Test
    void createSetsClientFromTokenAndRejectsNonClients() {
        when(users.findById("client-1")).thenReturn(Optional.of(client("client-1")));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));
        CreateJobRequest req = new CreateJobRequest();
        req.setTitle("Plomero");
        req.setCategory("Plomería");
        req.setDescription("fuga en la cocina");
        req.setSuggestedPrice(20000.0);

        JobDto created = service.create("client-1", req);

        assertEquals("client-1", created.getClientId());
        assertEquals("OPEN", created.getStatus());
        assertEquals("Cli", created.getClientName());
        assertEquals("Fuga en la cocina", created.getDescription());
        assertEquals(20000.0, created.getSuggestedPrice());

        User pro = client("pro-1");
        pro.setRole("PROFESSIONAL");
        when(users.findById("pro-1")).thenReturn(Optional.of(pro));
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.create("pro-1", req));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
    }

    @Test
    void getAllowsPublicJobsAndRestrictsPrivateOnes() {
        Job open = job("j1");
        when(jobs.findById("j1")).thenReturn(Optional.of(open));
        assertEquals("j1", service.get("stranger", "j1").getId());

        Job neg = job("j2");
        neg.setStatus("NEGOTIATING");
        when(jobs.findById("j2")).thenReturn(Optional.of(neg));
        assertEquals("j2", service.get("stranger", "j2").getId());

        Job assigned = job("j3");
        assigned.setStatus("NEGOTIATING");
        assigned.setProfessionalId("pro-1");
        when(jobs.findById("j3")).thenReturn(Optional.of(assigned));
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.get("stranger", "j3"));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
    }

    @Test
    void cancelGuardsParticipantAndClosedStates() {
        Job j = job("j1");
        when(jobs.findByIdForUpdate("j1")).thenReturn(Optional.of(j));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));
        when(users.findById("client-1")).thenReturn(Optional.of(client("client-1")));

        assertEquals("CANCELLED", service.cancel("client-1", "j1", null).getStatus());

        ResponseStatusException forbidden = assertThrows(ResponseStatusException.class,
            () -> service.cancel("other", "j1", null));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());

        j.setStatus("COMPLETED");
        ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
            () -> service.cancel("client-1", "j1", null));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());

        j.setStatus("IN_PROGRESS");
        ResponseStatusException inProgress = assertThrows(ResponseStatusException.class,
            () -> service.cancel("client-1", "j1", null));
        assertEquals(HttpStatus.CONFLICT, inProgress.getStatusCode());
    }

    @Test
    void startServicePostsSystemChatMessage() {
        Job j = job("j1");
        j.setStatus("ACCEPTED");
        j.setProfessionalId("pro-1");
        j.setVerificationCode("123456");
        when(jobs.findByIdForUpdate("j1")).thenReturn(Optional.of(j));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        service.startService("pro-1", "j1", "123456");

        verify(chat).postSystemMessage(eq("j1"), eq("Sistema"),
            org.mockito.ArgumentMatchers.contains("inició el servicio"));
    }

    @Test
    void cancelPostsReasonInSystemChatMessage() {
        Job j = job("j1");
        j.setStatus("ACCEPTED");
        j.setProfessionalId("pro-1");
        when(jobs.findByIdForUpdate("j1")).thenReturn(Optional.of(j));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));
        when(users.findById("client-1")).thenReturn(Optional.of(client("client-1")));

        service.cancel("client-1", "j1", "no era lo acordado");

        verify(chat).postSystemMessage(eq("j1"), eq("Sistema"),
            org.mockito.ArgumentMatchers.contains("no era lo acordado"));
    }





    @Test
    void createWithProfessionalAssignsAndNegotiates() {
        when(users.findById("client-1")).thenReturn(Optional.of(client("client-1")));
        User pro = client("pro-1");
        pro.setRole("PROFESSIONAL");
        when(users.findById("pro-1")).thenReturn(Optional.of(pro));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));
        CreateJobRequest req = new CreateJobRequest();
        req.setTitle("Directa");
        req.setProfessionalId("pro-1");

        JobDto created = service.create("client-1", req);

        assertEquals("NEGOTIATING", created.getStatus());
        assertEquals("pro-1", created.getProfessionalId());

        User notPro = client("other");
        when(users.findById("other")).thenReturn(Optional.of(notPro));
        CreateJobRequest bad = new CreateJobRequest();
        bad.setTitle("X");
        bad.setProfessionalId("other");
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.create("client-1", bad));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    void createHonorsClientProvidedIdAndRejectsDuplicates() {
        when(users.findById("client-1")).thenReturn(Optional.of(client("client-1")));
        when(jobs.existsById("chat_pro-1_123")).thenReturn(false);
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));
        CreateJobRequest req = new CreateJobRequest();
        req.setTitle("Chat directo");
        req.setId("chat_pro-1_123");

        JobDto created = service.create("client-1", req);

        assertEquals("chat_pro-1_123", created.getId());
        assertEquals("OPEN", created.getStatus());

        when(jobs.existsById("chat_pro-1_123")).thenReturn(true);
        ResponseStatusException dup = assertThrows(ResponseStatusException.class,
            () -> service.create("client-1", req));
        assertEquals(HttpStatus.CONFLICT, dup.getStatusCode());
    }

    @Test
    void createRejectsDuplicateActiveLocationCategory() {
        when(users.findById("client-1")).thenReturn(Optional.of(client("client-1")));
        Job existing = job("j0");
        existing.setStatus("OPEN");
        existing.setCategory("Plomería");
        existing.setDepartment("Antioquia");
        existing.setMunicipality("Rionegro");
        existing.setAddress("Cl 1");
        when(jobs.findByClientIdOrderByCreatedAtDesc("client-1")).thenReturn(List.of(existing));

        CreateJobRequest req = new CreateJobRequest();
        req.setTitle("Plomero");
        req.setCategory("Plomería");
        req.setDepartment("antioquia");
        req.setMunicipality("RIONEGRO");
        req.setAddress("  cl 1 ");
        ResponseStatusException dup = assertThrows(ResponseStatusException.class,
            () -> service.create("client-1", req));
        assertEquals(HttpStatus.CONFLICT, dup.getStatusCode());

        // Otra dirección sí se permite.
        req.setAddress("Cl 2");
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));
        JobDto created = service.create("client-1", req);
        assertEquals("OPEN", created.getStatus());

        // Cerradas no bloquean.
        existing.setStatus("CANCELLED");
        req.setAddress("Cl 1");
        JobDto created2 = service.create("client-1", req);
        assertEquals("OPEN", created2.getStatus());
    }

    @Test
    void createAllowsMultipleChatThreadsInSameLocation() {
        // Los hilos de consulta (chat_*) no son solicitudes de servicio y no
        // deben bloquearse por duplicado de ubicación/categoría: un cliente
        // puede consultar a varios profesionales de la misma zona.
        when(users.findById("client-1")).thenReturn(Optional.of(client("client-1")));
        User pro1 = client("pro-1");
        pro1.setRole("PROFESSIONAL");
        User pro2 = client("pro-2");
        pro2.setRole("PROFESSIONAL");
        when(users.findById("pro-1")).thenReturn(Optional.of(pro1));
        when(users.findById("pro-2")).thenReturn(Optional.of(pro2));
        Job existing = job("j0");
        existing.setStatus("OPEN");
        existing.setCategory("Plomería");
        existing.setDepartment("Antioquia");
        existing.setMunicipality("Rionegro");
        existing.setAddress("Cl 1");
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        CreateJobRequest first = new CreateJobRequest();
        first.setId("chat_" + "a".repeat(32));
        first.setTitle("Consulta");
        first.setCategory("Plomería");
        first.setDepartment("Antioquia");
        first.setMunicipality("Rionegro");
        first.setAddress("Cl 1");
        first.setProfessionalId("pro-1");
        JobDto created = service.create("client-1", first);
        assertEquals("NEGOTIATING", created.getStatus());

        CreateJobRequest second = new CreateJobRequest();
        second.setId("chat_" + "b".repeat(32));
        second.setTitle("Consulta");
        second.setCategory("Plomería");
        second.setDepartment("Antioquia");
        second.setMunicipality("Rionegro");
        second.setAddress("Cl 1");
        second.setProfessionalId("pro-2");
        JobDto created2 = service.create("client-1", second);
        assertEquals("NEGOTIATING", created2.getStatus());
    }

    @Test
    void listEnforcesFilters() {
        when(jobs.findByClientIdOrProfessionalIdOrderByCreatedAtDesc("u", "u"))
            .thenReturn(List.of(job("j1")));

        assertEquals(1, service.list("u", null, null, null).size());

        ResponseStatusException e1 = assertThrows(ResponseStatusException.class,
            () -> service.list("u", "other", null, null));
        assertEquals(HttpStatus.FORBIDDEN, e1.getStatusCode());

        ResponseStatusException e2 = assertThrows(ResponseStatusException.class,
            () -> service.list("u", null, null, "NEGOTIATING"));
        assertEquals(HttpStatus.FORBIDDEN, e2.getStatusCode());

        verify(jobs).findByClientIdOrProfessionalIdOrderByCreatedAtDesc("u", "u");
    }

    @Test
    void startAndFinishServiceGuardStates() {
        Job j = job("j1");
        j.setStatus("ACCEPTED");
        j.setProfessionalId("pro-1");
        when(jobs.findByIdForUpdate("j1")).thenReturn(Optional.of(j));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        j.setVerificationCode("123456");
        JobDto started = service.startService("pro-1", "j1", "123456");
        assertEquals("IN_PROGRESS", started.getStatus());

        ResponseStatusException notAccepted = assertThrows(ResponseStatusException.class,
            () -> service.startService("pro-1", "j1", "123456"));
        assertEquals(HttpStatus.CONFLICT, notAccepted.getStatusCode());

        ResponseStatusException forbidden = assertThrows(ResponseStatusException.class,
            () -> service.finishService("other", "j1", 5, null));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());

        // stars=5 es una calificación válida
        JobDto finished = service.finishService("pro-1", "j1", 5, "Buen cliente");
        assertEquals("COMPLETED", finished.getStatus());
        verify(ratingService).rate(eq("pro-1"), eq("j1"), any(com.galibu.backend.ratings.dto.CreateRatingRequest.class));

        // Segundo participante: el servicio ya está COMPLETED, solo se registra
        // su calificación (sin repetir mensajes de sistema ni notificaciones).
        JobDto finishedByClient = service.finishService("client-1", "j1", 4, "Buen profesional");
        assertEquals("COMPLETED", finishedByClient.getStatus());
        verify(ratingService).rate(eq("client-1"), eq("j1"), any(com.galibu.backend.ratings.dto.CreateRatingRequest.class));
    }

    @Test
    void finishAllowsOptionalRating() {
        // stars=null (sin calificar) es válido
        Job j = job("j1");
        j.setStatus("IN_PROGRESS");
        j.setProfessionalId("pro-1");
        when(jobs.findByIdForUpdate("j1")).thenReturn(Optional.of(j));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        JobDto finished = service.finishService("pro-1", "j1", null, null);
        assertEquals("COMPLETED", finished.getStatus());
        // Sin calificación no se llama al ratingService
        verify(ratingService, org.mockito.Mockito.never()).rate(any(), any(), any());
    }


    @Test
    void applyCreatesChildApplicationAndIsIdempotent() {
        Job parent = job("parent");
        parent.setStatus("OPEN");
        parent.setClientId("client-1");
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        User pro = client("pro-1");
        pro.setRole("PROFESSIONAL");
        when(users.findById("pro-1")).thenReturn(Optional.of(pro));
        when(jobs.findByParentJobIdAndProfessionalId("parent", "pro-1")).thenReturn(List.of());
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        JobDto app = service.apply("pro-1", "parent");
        assertTrue(app.getId().startsWith("app_"));
        assertEquals("parent", app.getParentJobId());
        assertEquals("NEGOTIATING", app.getStatus());
        assertEquals("pro-1", app.getProfessionalId());

        // Idempotente: si ya existe una postulación activa, se devuelve la misma.
        Job existing = job("app_existing");
        existing.setParentJobId("parent");
        existing.setProfessionalId("pro-1");
        existing.setStatus("NEGOTIATING");
        when(jobs.findByParentJobIdAndProfessionalId("parent", "pro-1")).thenReturn(List.of(existing));
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        JobDto again = service.apply("pro-1", "parent");
        assertEquals("app_existing", again.getId());
    }

    @Test
    void clientAcceptClosesSiblingApplications() {
        Job child = job("app_1");
        child.setParentJobId("parent");
        child.setStatus("NEGOTIATING");
        child.setProfessionalId("pro-1");
        child.setClientId("client-1");
        Job parent = job("parent");
        parent.setStatus("OPEN");
        parent.setClientId("client-1");
        when(jobs.findByIdForUpdate("app_1")).thenReturn(Optional.of(child));
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));

        Job sibling = job("app_2");
        sibling.setParentJobId("parent");
        sibling.setStatus("NEGOTIATING");
        sibling.setProfessionalId("pro-2");
        when(jobs.findByParentJobIdOrderByCreatedAtDesc("parent")).thenReturn(List.of(child, sibling));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        JobDto accepted = service.clientAccept("client-1", "app_1");
        assertEquals("ACCEPTED", accepted.getStatus());
        verify(chat).postSystemMessage(eq("app_2"), eq("Sistema"),
            org.mockito.ArgumentMatchers.contains("otro profesional"));
    }

    @Test
    void rejectApplicationClosesOnlyThatConversation() {
        Job child = job("app_1");
        child.setParentJobId("parent");
        child.setStatus("NEGOTIATING");
        child.setProfessionalId("pro-1");
        child.setClientId("client-1");
        Job parent = job("parent");
        parent.setStatus("OPEN");
        parent.setClientId("client-1");
        when(jobs.findByIdForUpdate("app_1")).thenReturn(Optional.of(child));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        JobDto rejected = service.rejectApplication("client-1", "app_1");

        assertEquals("CANCELLED", rejected.getStatus());
        // La solicitud padre sigue abierta para las demás postulaciones.
        assertEquals("OPEN", parent.getStatus());
        verify(chat).postSystemMessage(eq("app_1"), eq("Sistema"),
            org.mockito.ArgumentMatchers.contains("rechaz"));
    }

    @Test
    void createReusesActiveDirectChatForSameProfessional() {
        when(users.findById("client-1")).thenReturn(Optional.of(client("client-1")));
        User pro = client("pro-1");
        pro.setRole("PROFESSIONAL");
        when(users.findById("pro-1")).thenReturn(Optional.of(pro));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        // Primera consulta: se crea.
        CreateJobRequest req1 = new CreateJobRequest();
        req1.setTitle("Consulta");
        req1.setId("chat_pro-1_1");
        req1.setProfessionalId("pro-1");
        JobDto first = service.create("client-1", req1);
        assertEquals("chat_pro-1_1", first.getId());

        // Segunda consulta al mismo profesional: se reutiliza la existente.
        Job existing = job("chat_pro-1_1");
        existing.setClientId("client-1");
        existing.setProfessionalId("pro-1");
        existing.setStatus("NEGOTIATING");
        when(jobs.findByClientIdOrderByCreatedAtDesc("client-1")).thenReturn(List.of(existing));

        CreateJobRequest req2 = new CreateJobRequest();
        req2.setTitle("Consulta 2");
        req2.setId("chat_pro-1_2");
        req2.setProfessionalId("pro-1");
        JobDto second = service.create("client-1", req2);
        assertEquals("chat_pro-1_1", second.getId());
    }

    @Test
    void deleteBlocksAcceptedAndInProgressJobs() {
        Job j = job("j1");
        j.setStatus("ACCEPTED");
        when(jobs.findByIdForUpdate("j1")).thenReturn(Optional.of(j));

        ResponseStatusException blocked = assertThrows(ResponseStatusException.class,
            () -> service.delete("client-1", "j1"));
        assertEquals(HttpStatus.CONFLICT, blocked.getStatusCode());

        j.setStatus("IN_PROGRESS");
        ResponseStatusException blocked2 = assertThrows(ResponseStatusException.class,
            () -> service.delete("client-1", "j1"));
        assertEquals(HttpStatus.CONFLICT, blocked2.getStatusCode());
    }

    private ResponseStatusException quotaExhausted() {
        return new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED,
            "Usaste tus 3 servicios gratis. Activa Bues Pro para seguir tomando trabajos.");
    }

    @Test
    void applyBlockedWhenFreeQuotaExhausted() {
        Job parent = job("parent");
        parent.setStatus("OPEN");
        parent.setClientId("client-1");
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        User pro = client("pro-1");
        pro.setRole("PROFESSIONAL");
        when(users.findById("pro-1")).thenReturn(Optional.of(pro));
        when(jobs.findByParentJobIdAndProfessionalId("parent", "pro-1")).thenReturn(List.of());
        doThrow(quotaExhausted()).when(subscriptions).assertCanWork("pro-1");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.apply("pro-1", "parent"));
        assertEquals(HttpStatus.PAYMENT_REQUIRED, ex.getStatusCode());
        verify(jobs, never()).save(any(Job.class));
    }

    @Test
    void applyAllowedWhenQuotaAvailableVerifiesGate() {
        Job parent = job("parent");
        parent.setStatus("OPEN");
        parent.setClientId("client-1");
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        User pro = client("pro-1");
        pro.setRole("PROFESSIONAL");
        when(users.findById("pro-1")).thenReturn(Optional.of(pro));
        when(jobs.findByParentJobIdAndProfessionalId("parent", "pro-1")).thenReturn(List.of());
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        JobDto app = service.apply("pro-1", "parent");

        assertEquals("NEGOTIATING", app.getStatus());
        verify(subscriptions).assertCanWork("pro-1");
    }

    @Test
    void clientAcceptBlockedWhenProfessionalQuotaExhausted() {
        Job child = job("app_1");
        child.setParentJobId("parent");
        child.setStatus("NEGOTIATING");
        child.setProfessionalId("pro-1");
        child.setClientId("client-1");
        Job parent = job("parent");
        parent.setStatus("OPEN");
        parent.setClientId("client-1");
        when(jobs.findByIdForUpdate("app_1")).thenReturn(Optional.of(child));
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        doThrow(quotaExhausted()).when(subscriptions).assertCanWork("pro-1");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.clientAccept("client-1", "app_1"));
        assertEquals(HttpStatus.PAYMENT_REQUIRED, ex.getStatusCode());
        assertEquals("NEGOTIATING", child.getStatus());
        verify(jobs, never()).save(any(Job.class));
    }

    @Test
    void professionalAcceptBlockedWhenQuotaExhausted() {
        Job j = job("j1");
        j.setStatus("NEGOTIATING");
        j.setProfessionalId("pro-1");
        j.setClientId("client-1");
        when(jobs.findByIdForUpdate("j1")).thenReturn(Optional.of(j));
        doThrow(quotaExhausted()).when(subscriptions).assertCanWork("pro-1");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.professionalAccept("pro-1", "j1"));
        assertEquals(HttpStatus.PAYMENT_REQUIRED, ex.getStatusCode());
        assertEquals("NEGOTIATING", j.getStatus());
        verify(jobs, never()).save(any(Job.class));
    }

    @Test
    void startDirectServiceBlockedWhenQuotaExhausted() {
        Job j = job("j1");
        j.setStatus("NEGOTIATING");
        j.setProfessionalId("pro-1");
        j.setVerificationCode("123456");
        when(jobs.findByIdForUpdate("j1")).thenReturn(Optional.of(j));
        doThrow(quotaExhausted()).when(subscriptions).assertCanWork("pro-1");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.startService("pro-1", "j1", "123456"));
        assertEquals(HttpStatus.PAYMENT_REQUIRED, ex.getStatusCode());
        assertEquals("NEGOTIATING", j.getStatus());
        verify(jobs, never()).save(any(Job.class));
    }

    @Test
    void startAcceptedServiceUsesCountedGate() {
        Job j = job("j1");
        j.setStatus("ACCEPTED");
        j.setProfessionalId("pro-1");
        j.setVerificationCode("123456");
        when(jobs.findByIdForUpdate("j1")).thenReturn(Optional.of(j));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        JobDto started = service.startService("pro-1", "j1", "123456");

        assertEquals("IN_PROGRESS", started.getStatus());
        verify(subscriptions).assertCanStartCountedService("pro-1");
        verify(subscriptions, never()).assertCanWork(any());
    }

    @Test
    void clientAcceptAssignsChosenProfessionalToParentRequest() {
        Job child = job("app_1");
        child.setParentJobId("parent");
        child.setStatus("NEGOTIATING");
        child.setProfessionalId("pro-1");
        child.setProfessionalName("Pro Uno");
        child.setClientId("client-1");
        Job parent = job("parent");
        parent.setStatus("OPEN");
        parent.setClientId("client-1");
        when(jobs.findByIdForUpdate("app_1")).thenReturn(Optional.of(child));
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        when(jobs.findByParentJobIdOrderByCreatedAtDesc("parent")).thenReturn(List.of(child));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        JobDto accepted = service.clientAccept("client-1", "app_1");

        assertEquals("ACCEPTED", accepted.getStatus());
        assertEquals("ASSIGNED", parent.getStatus());
        // El padre queda con el profesional elegido para mostrar su tarjeta,
        // igual que una contratación directa aceptada.
        assertEquals("pro-1", parent.getProfessionalId());
        assertEquals("Pro Uno", parent.getProfessionalName());
    }

    @Test
    void clientAcceptRejectsWhenParentAlreadyAssigned() {
        Job child = job("app_2");
        child.setParentJobId("parent");
        child.setStatus("NEGOTIATING");
        child.setProfessionalId("pro-2");
        child.setClientId("client-1");
        Job parent = job("parent");
        parent.setStatus("ASSIGNED");
        parent.setClientId("client-1");
        when(jobs.findByIdForUpdate("app_2")).thenReturn(Optional.of(child));
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.clientAccept("client-1", "app_2"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals("NEGOTIATING", child.getStatus());
        verify(jobs, never()).save(any(Job.class));
    }

    @Test
    void verificationCodeIsOnlyExposedToClientWithAcceptedProfessional() {
        Job openParent = job("parent");
        openParent.setStatus("OPEN");
        openParent.setVerificationCode("123456");
        // Sin profesional asignado el cliente no ve código.
        assertNull(JobDto.from(openParent, "client-1").getVerificationCode());

        Job pendingChild = job("app_1");
        pendingChild.setParentJobId("parent");
        pendingChild.setStatus("NEGOTIATING");
        pendingChild.setProfessionalId("pro-1");
        pendingChild.setVerificationCode("123456");
        // Postulación pendiente: aún no se muestra.
        assertNull(JobDto.from(pendingChild, "client-1").getVerificationCode());

        Job acceptedChild = job("app_1");
        acceptedChild.setParentJobId("parent");
        acceptedChild.setStatus("ACCEPTED");
        acceptedChild.setProfessionalId("pro-1");
        acceptedChild.setVerificationCode("123456");
        assertEquals("123456", JobDto.from(acceptedChild, "client-1").getVerificationCode());
        // El profesional nunca recibe el código por API.
        assertNull(JobDto.from(acceptedChild, "pro-1").getVerificationCode());

        Job assignedParent = job("parent");
        assignedParent.setStatus("ASSIGNED");
        assignedParent.setProfessionalId("pro-1");
        assignedParent.setVerificationCode("123456");
        assertEquals("123456", JobDto.from(assignedParent, "client-1").getVerificationCode());

        Job inProgress = job("app_1");
        inProgress.setStatus("IN_PROGRESS");
        inProgress.setProfessionalId("pro-1");
        inProgress.setVerificationCode("123456");
        // Ya iniciado (o cerrado): no se vuelve a exponer.
        assertNull(JobDto.from(inProgress, "client-1").getVerificationCode());
    }

    @Test
    void startServiceConsumesCodeOnApplicationAndParent() {
        Job child = job("app_1");
        child.setParentJobId("parent");
        child.setStatus("ACCEPTED");
        child.setProfessionalId("pro-1");
        child.setVerificationCode("123456");
        Job parent = job("parent");
        parent.setStatus("ASSIGNED");
        parent.setProfessionalId("pro-1");
        parent.setVerificationCode("123456");
        when(jobs.findByIdForUpdate("app_1")).thenReturn(Optional.of(child));
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        JobDto started = service.startService("pro-1", "app_1", "123456");

        assertEquals("IN_PROGRESS", started.getStatus());
        assertNull(child.getVerificationCode());
        assertNull(parent.getVerificationCode());
        assertNull(started.getVerificationCode());
    }

    @Test
    void cancelOpenParentCancelsNegotiatingApplications() {
        Job parent = job("parent");
        parent.setStatus("OPEN");
        parent.setClientId("client-1");
        Job app1 = job("app_1");
        app1.setParentJobId("parent");
        app1.setStatus("NEGOTIATING");
        app1.setProfessionalId("pro-1");
        Job app2 = job("app_2");
        app2.setParentJobId("parent");
        app2.setStatus("NEGOTIATING");
        app2.setProfessionalId("pro-2");
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        when(jobs.findByIdForUpdate("app_1")).thenReturn(Optional.of(app1));
        when(jobs.findByIdForUpdate("app_2")).thenReturn(Optional.of(app2));
        when(jobs.findByParentJobIdOrderByCreatedAtDesc("parent")).thenReturn(List.of(app1, app2));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));
        when(users.findById("client-1")).thenReturn(Optional.of(client("client-1")));

        service.cancel("client-1", "parent", null);

        assertEquals("CANCELLED", parent.getStatus());
        assertEquals("CANCELLED", app1.getStatus());
        assertEquals("CANCELLED", app2.getStatus());
        assertEquals("La solicitud fue cancelada", app1.getCompletionReview());
        assertEquals("La solicitud fue cancelada", app2.getCompletionReview());
        verify(notifications).notifyUser(eq("pro-1"), anyString(), anyString(), eq("app_1"));
        verify(notifications).notifyUser(eq("pro-2"), anyString(), anyString(), eq("app_2"));
    }

    @Test
    void cancelParentCancelsAllActiveChildApplicationsIncludingInProgress() {
        Job parent = job("parent");
        parent.setStatus("ASSIGNED");
        parent.setClientId("client-1");
        parent.setProfessionalId("pro-1");
        Job negotiating = job("app_1");
        negotiating.setParentJobId("parent");
        negotiating.setStatus("NEGOTIATING");
        negotiating.setProfessionalId("pro-2");
        Job inProgress = job("app_2");
        inProgress.setParentJobId("parent");
        inProgress.setStatus("IN_PROGRESS");
        inProgress.setProfessionalId("pro-1");
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        when(jobs.findByIdForUpdate("app_1")).thenReturn(Optional.of(negotiating));
        when(jobs.findByIdForUpdate("app_2")).thenReturn(Optional.of(inProgress));
        when(jobs.findByParentJobIdOrderByCreatedAtDesc("parent"))
            .thenReturn(List.of(negotiating, inProgress));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));
        when(users.findById("client-1")).thenReturn(Optional.of(client("client-1")));

        service.cancel("client-1", "parent", "ya no la necesito");

        // Regla confirmada: cancelar la solicitud padre cierra todas sus hijas,
        // incluidas las que ya estaban en curso.
        assertEquals("CANCELLED", parent.getStatus());
        assertEquals("CANCELLED", negotiating.getStatus());
        assertEquals("CANCELLED", inProgress.getStatus());
        assertEquals("La solicitud fue cancelada", negotiating.getCompletionReview());
        assertEquals("La solicitud fue cancelada", inProgress.getCompletionReview());
    }

    @Test
    void cancelAcceptedApplicationReopensParentAndClearsProfessional() {
        Job child = job("app_1");
        child.setParentJobId("parent");
        child.setStatus("ACCEPTED");
        child.setProfessionalId("pro-1");
        Job parent = job("parent");
        parent.setStatus("ASSIGNED");
        parent.setProfessionalId("pro-1");
        parent.setProfessionalName("Pro Uno");
        when(jobs.findByIdForUpdate("app_1")).thenReturn(Optional.of(child));
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));
        when(users.findById("client-1")).thenReturn(Optional.of(client("client-1")));

        service.cancel("client-1", "app_1", "ya no lo necesito");

        assertEquals("CANCELLED", child.getStatus());
        assertEquals("OPEN", parent.getStatus());
        assertNull(parent.getProfessionalId());
        assertNull(parent.getProfessionalName());
    }

    private Job activePairJob(String id, String status, String category) {
        Job existing = job(id);
        existing.setClientId("client-1");
        existing.setProfessionalId("pro-1");
        existing.setCategory(category);
        existing.setStatus(status);
        return existing;
    }

    private void stubActivePairJobs(Job... existing) {
        when(jobs.findByClientIdAndProfessionalIdAndStatusIn(
            "client-1", "pro-1", List.of("ACCEPTED", "IN_PROGRESS")))
            .thenReturn(List.of(existing));
    }

    @Test
    void createDirectBlockedWhenSameClientProCategoryAlreadyAccepted() {
        when(users.findById("client-1")).thenReturn(Optional.of(client("client-1")));
        User pro = client("pro-1");
        pro.setRole("PROFESSIONAL");
        when(users.findById("pro-1")).thenReturn(Optional.of(pro));
        stubActivePairJobs(activePairJob("job_old", "ACCEPTED", "Plomería"));

        CreateJobRequest req = new CreateJobRequest();
        req.setTitle("Servicio de Plomería");
        req.setCategory("Plomería");
        req.setProfessionalId("pro-1");
        req.setSource("DIRECTORY");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.create("client-1", req));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals(JobService.MSG_CLIENT_ALREADY_HIRED_ANY_CATEGORY, ex.getReason());
        verify(jobs, never()).save(any(Job.class));
    }

    @Test
    void createDirectBlockedWhenActiveJobIsDifferentCategory() {
        when(users.findById("client-1")).thenReturn(Optional.of(client("client-1")));
        User pro = client("pro-1");
        pro.setRole("PROFESSIONAL");
        when(users.findById("pro-1")).thenReturn(Optional.of(pro));
        stubActivePairJobs(activePairJob("job_old", "IN_PROGRESS", "Carpintería"));

        CreateJobRequest req = new CreateJobRequest();
        req.setTitle("Servicio de Plomería");
        req.setCategory("Plomería");
        req.setProfessionalId("pro-1");
        req.setSource("DIRECTORY");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.create("client-1", req));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals(JobService.MSG_CLIENT_ALREADY_HIRED_ANY_CATEGORY, ex.getReason());
        verify(jobs, never()).save(any(Job.class));
    }

    @Test
    void createDirectChecksOnlyAcceptedAndInProgressPairStatuses() {
        when(users.findById("client-1")).thenReturn(Optional.of(client("client-1")));
        User pro = client("pro-1");
        pro.setRole("PROFESSIONAL");
        when(users.findById("pro-1")).thenReturn(Optional.of(pro));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        CreateJobRequest req = new CreateJobRequest();
        req.setTitle("Servicio de Plomería");
        req.setCategory("plomería");
        req.setProfessionalId("pro-1");
        req.setSource("DIRECTORY");

        service.create("client-1", req);

        // NEGOTIATING, COMPLETED, CANCELLED o CLOSED no bloquean: solo ACCEPTED/IN_PROGRESS.
        verify(jobs).findByClientIdAndProfessionalIdAndStatusIn(
            "client-1", "pro-1", List.of("ACCEPTED", "IN_PROGRESS"));
    }

    @Test
    void applyBlockedWhenProfessionalAlreadyWorkingWithClientSameCategory() {
        Job parent = job("parent");
        parent.setStatus("OPEN");
        parent.setClientId("client-1");
        parent.setCategory("Plomería");
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        User pro = client("pro-1");
        pro.setRole("PROFESSIONAL");
        when(users.findById("pro-1")).thenReturn(Optional.of(pro));
        when(jobs.findByParentJobIdAndProfessionalId("parent", "pro-1")).thenReturn(List.of());
        stubActivePairJobs(activePairJob("app_old", "IN_PROGRESS", "Plomería"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.apply("pro-1", "parent"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals(JobService.MSG_PRO_ALREADY_WORKING, ex.getReason());
        verify(jobs, never()).save(any(Job.class));
        verify(subscriptions, never()).assertCanWork(anyString());
    }

    @Test
    void applyAllowedWhenActiveJobIsDifferentCategory() {
        Job parent = job("parent");
        parent.setStatus("OPEN");
        parent.setClientId("client-1");
        parent.setCategory("Plomería");
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        User pro = client("pro-1");
        pro.setRole("PROFESSIONAL");
        when(users.findById("pro-1")).thenReturn(Optional.of(pro));
        when(jobs.findByParentJobIdAndProfessionalId("parent", "pro-1")).thenReturn(List.of());
        stubActivePairJobs(activePairJob("app_old", "ACCEPTED", "Carpintería"));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        JobDto app = service.apply("pro-1", "parent");
        assertEquals("NEGOTIATING", app.getStatus());
        assertEquals("Plomería", app.getCategory());
    }

    @Test
    void clientAcceptBlockedWhenAnotherActiveJobSameProCategory() {
        Job child = job("app_1");
        child.setParentJobId("parent");
        child.setStatus("NEGOTIATING");
        child.setProfessionalId("pro-1");
        child.setClientId("client-1");
        child.setCategory("Plomería");
        Job parent = job("parent");
        parent.setStatus("OPEN");
        parent.setClientId("client-1");
        parent.setCategory("Plomería");
        when(jobs.findByIdForUpdate("app_1")).thenReturn(Optional.of(child));
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        stubActivePairJobs(activePairJob("app_old", "ACCEPTED", "Plomería"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.clientAccept("client-1", "app_1"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals(JobService.MSG_CLIENT_ALREADY_HIRED, ex.getReason());
        assertEquals("NEGOTIATING", child.getStatus());
        assertEquals("OPEN", parent.getStatus());
        verify(jobs, never()).save(any(Job.class));
        verify(subscriptions, never()).assertCanWork(anyString());
    }

    @Test
    void clientAcceptAllowedWhenAnotherActiveJobIsDifferentCategory() {
        Job child = job("app_1");
        child.setParentJobId("parent");
        child.setStatus("NEGOTIATING");
        child.setProfessionalId("pro-1");
        child.setClientId("client-1");
        child.setCategory("Plomería");
        Job parent = job("parent");
        parent.setStatus("OPEN");
        parent.setClientId("client-1");
        parent.setCategory("Plomería");
        when(jobs.findByIdForUpdate("app_1")).thenReturn(Optional.of(child));
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        stubActivePairJobs(activePairJob("app_old", "ACCEPTED", "Carpintería"));
        when(jobs.findByParentJobIdOrderByCreatedAtDesc("parent")).thenReturn(List.of(child));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        JobDto accepted = service.clientAccept("client-1", "app_1");
        assertEquals("ACCEPTED", accepted.getStatus());
        assertEquals("ASSIGNED", parent.getStatus());
    }

    @Test
    void professionalAcceptDirectBlockedWhenAnotherActiveJobSameClientCategory() {
        Job j = job("j1");
        j.setStatus("NEGOTIATING");
        j.setProfessionalId("pro-1");
        j.setClientId("client-1");
        j.setCategory("Plomería");
        when(jobs.findByIdForUpdate("j1")).thenReturn(Optional.of(j));
        stubActivePairJobs(activePairJob("j_old", "ACCEPTED", "Plomería"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.professionalAccept("pro-1", "j1"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals(JobService.MSG_PRO_ALREADY_WORKING_ANY_CATEGORY, ex.getReason());
        assertEquals("NEGOTIATING", j.getStatus());
        verify(jobs, never()).save(any(Job.class));
        verify(subscriptions, never()).assertCanWork(anyString());
    }

    @Test
    void professionalAcceptDirectBlockedWhenAnotherActiveJobDifferentCategory() {
        Job j = job("j1");
        j.setStatus("NEGOTIATING");
        j.setProfessionalId("pro-1");
        j.setClientId("client-1");
        j.setCategory("Plomería");
        when(jobs.findByIdForUpdate("j1")).thenReturn(Optional.of(j));
        stubActivePairJobs(activePairJob("j_old", "IN_PROGRESS", "Carpintería"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.professionalAccept("pro-1", "j1"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals(JobService.MSG_PRO_ALREADY_WORKING_ANY_CATEGORY, ex.getReason());
        assertEquals("NEGOTIATING", j.getStatus());
        verify(jobs, never()).save(any(Job.class));
        verify(subscriptions, never()).assertCanWork(anyString());
    }

    @Test
    void startServiceDirectBlockedWhenAnotherActiveJobSameClientCategory() {
        Job j = job("j1");
        j.setStatus("NEGOTIATING");
        j.setProfessionalId("pro-1");
        j.setClientId("client-1");
        j.setCategory("Plomería");
        j.setVerificationCode("123456");
        when(jobs.findByIdForUpdate("j1")).thenReturn(Optional.of(j));
        stubActivePairJobs(activePairJob("j_old", "IN_PROGRESS", "Plomería"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.startService("pro-1", "j1", "123456"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals(JobService.MSG_PRO_ALREADY_WORKING_ANY_CATEGORY, ex.getReason());
        assertEquals("NEGOTIATING", j.getStatus());
        assertEquals("123456", j.getVerificationCode());
        verify(jobs, never()).save(any(Job.class));
    }

    @Test
    void startServiceDirectBlockedWhenAnotherActiveJobDifferentCategory() {
        Job j = job("j1");
        j.setStatus("ACCEPTED");
        j.setProfessionalId("pro-1");
        j.setClientId("client-1");
        j.setCategory("Plomería");
        j.setVerificationCode("123456");
        when(jobs.findByIdForUpdate("j1")).thenReturn(Optional.of(j));
        stubActivePairJobs(activePairJob("j_old", "ACCEPTED", "Carpintería"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> service.startService("pro-1", "j1", "123456"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals(JobService.MSG_PRO_ALREADY_WORKING_ANY_CATEGORY, ex.getReason());
        assertEquals("ACCEPTED", j.getStatus());
        assertEquals("123456", j.getVerificationCode());
        verify(jobs, never()).save(any(Job.class));
    }

    @Test
    void startServiceApplicationAllowedWhenActiveJobDifferentCategory() {
        Job child = job("app_1");
        child.setParentJobId("parent");
        child.setStatus("ACCEPTED");
        child.setProfessionalId("pro-1");
        child.setClientId("client-1");
        child.setCategory("Plomería");
        child.setVerificationCode("123456");
        Job parent = job("parent");
        parent.setStatus("ASSIGNED");
        when(jobs.findByIdForUpdate("app_1")).thenReturn(Optional.of(child));
        when(jobs.findByIdForUpdate("parent")).thenReturn(Optional.of(parent));
        stubActivePairJobs(activePairJob("app_old", "IN_PROGRESS", "Carpintería"));
        when(jobs.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        JobDto started = service.startService("pro-1", "app_1", "123456");
        assertEquals("IN_PROGRESS", started.getStatus());
    }
}
