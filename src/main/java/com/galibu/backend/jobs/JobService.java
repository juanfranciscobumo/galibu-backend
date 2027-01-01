package com.galibu.backend.jobs;

import com.galibu.backend.common.TextUtils;
import com.galibu.backend.chat.ChatService;
import com.galibu.backend.jobs.dto.CreateJobRequest;
import com.galibu.backend.jobs.dto.JobDto;
import com.galibu.backend.notifications.NotificationService;
import com.galibu.backend.subscription.SubscriptionService;
import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.security.SecureRandom;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JobService {

    private static final int MAX_START_SERVICE_ATTEMPTS = 5;
    private static final long START_SERVICE_WINDOW_MS = 15 * 60 * 1000L;
    /** Estados que bloquean otra contratación del mismo par cliente-profesional (por categoría en ofertas indirectas; cualquier categoría en directas). */
    private static final List<String> ACTIVE_PAIR_STATUSES = List.of("ACCEPTED", "IN_PROGRESS");
    static final String MSG_CLIENT_ALREADY_HIRED = "Ya tienes un servicio aceptado o en progreso con este profesional en esta categoría. Debes esperar a que finalice o se cancele para volver a contratarlo.";
    static final String MSG_CLIENT_ALREADY_HIRED_ANY_CATEGORY = "Ya tienes un servicio aceptado o en progreso con este profesional. Debes esperar a que finalice o se cancele para volver a contratarlo.";
    static final String MSG_PRO_ALREADY_WORKING = "Ya tienes un servicio aceptado o en progreso con este cliente en esta categoría. Debes esperar a que finalice o se cancele para volver a trabajar con este cliente.";
    static final String MSG_PRO_ALREADY_WORKING_ANY_CATEGORY = "Ya tienes un servicio aceptado o en progreso con este cliente. Debes esperar a que finalice o se cancele para volver a trabajar con este cliente.";
    private final ConcurrentMap<String, List<Long>> startServiceAttempts = new ConcurrentHashMap<>();

    private final JobRepository jobs;
    private final UserRepository users;
    private final com.galibu.backend.ratings.RatingService ratingService;
    private final SubscriptionService subscriptions;
    private final ChatService chat;
    private final NotificationService notifications;

    public JobService(JobRepository jobs, UserRepository users,
            com.galibu.backend.ratings.RatingService ratingService,
            SubscriptionService subscriptions, ChatService chat,
            NotificationService notifications) {
        this.jobs = jobs;
        this.users = users;
        this.ratingService = ratingService;
        this.subscriptions = subscriptions;
        this.chat = chat;
        this.notifications = notifications;
    }

    @Transactional(readOnly = true)
    public List<JobDto> list(String uid, String clientId, String professionalId, String status) {
        boolean mine = clientId == null && professionalId == null && status == null;
        if (mine) {
            return toDto(jobs.findByClientIdOrProfessionalIdOrderByCreatedAtDesc(uid, uid), uid);
        }
        if (clientId != null && !clientId.equals(uid)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo puedes listar tus propias solicitudes");
        }
        if (professionalId != null && !professionalId.equals(uid)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo puedes listar tus propios trabajos");
        }
        if (status != null && !"OPEN".equalsIgnoreCase(status)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo la lista OPEN es pública");
        }
        Set<String> seen = new LinkedHashSet<>();
        List<Job> merged = new ArrayList<>();
        if (clientId != null) {
            for (Job j : jobs.findByClientIdOrderByCreatedAtDesc(clientId)) {
                if (seen.add(j.getId())) {
                    merged.add(j);
                }
            }
        }
        if (professionalId != null) {
            for (Job j : jobs.findByProfessionalIdOrderByCreatedAtDesc(professionalId)) {
                if (seen.add(j.getId())) {
                    merged.add(j);
                }
            }
        }
        if (status != null) {
            // La lista pública incluye OPEN y las negociaciones aún sin
            // profesional asignado: una oferta no debe "robarle" la solicitud
            // al resto del tablero.
            for (Job j : jobs.findByStatusInOrderByCreatedAtDesc(List.of("OPEN", "NEGOTIATING"))) {
                if (isPublic(j) && seen.add(j.getId())) {
                    merged.add(j);
                }
            }
        }
        merged.sort((a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt()));
        return toDto(merged, uid);
    }

    @Transactional(readOnly = true)
    public JobDto get(String uid, String jobId) {
        Job job = findOr404(jobId);
        if (isPublic(job)) {
            return JobDto.from(job, uid);
        }
        requireParticipant(uid, job);
        return JobDto.from(job, uid);
    }

    @Transactional
    public JobDto create(String uid, CreateJobRequest req) {
        User user = findUserOr404(uid);
        if (!"CLIENT".equals(user.getRole()) && !"BOTH".equals(user.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo un cliente puede crear solicitudes");
        }
        rejectDuplicateActiveRequest(uid, req);
        // Anti-spam de fan-out: crear una solicitud abierta notifica a todos los
        // profesionales compatibles; limitar el ritmo de creación por cliente.
        long recentCutoff = System.currentTimeMillis() - 3_600_000L;
        long recentOpen = jobs.findByClientIdOrderByCreatedAtDesc(uid).stream()
            .filter(j -> j.getCreatedAt() >= recentCutoff
                && ("OPEN".equals(j.getStatus()) || "NEGOTIATING".equals(j.getStatus())))
            .count();
        if (recentOpen >= 10) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "Has creado demasiadas solicitudes en poco tiempo. Inténtalo más tarde.");
        }

        // Hilo de consulta directa (chat_...): reutilizar el activo existente
        // para el mismo par (cliente, profesional) en vez de crear duplicados.
        if (req.getId() != null && req.getId().startsWith("chat_")
                && req.getProfessionalId() != null && !req.getProfessionalId().isBlank()) {
            for (Job existing : jobs.findByClientIdOrderByCreatedAtDesc(uid)) {
                if (existing.getId() == null || !existing.getId().startsWith("chat_")) continue;
                if (!req.getProfessionalId().equals(existing.getProfessionalId())) continue;
                if ("COMPLETED".equals(existing.getStatus()) || "CANCELLED".equals(existing.getStatus())) continue;
                return JobDto.from(existing, uid);
            }
        }

        Job job = new Job();
        job.setId(resolveJobId(req.getId()));
        job.setCategory(TextUtils.capitalizeFirst(req.getCategory() == null ? "" : req.getCategory()));
        job.setTitle(TextUtils.capitalizeFirst(req.getTitle()));
        job.setDescription(TextUtils.capitalizeFirst(req.getDescription()));
        job.setBudgetMin(req.getBudgetMin());
        job.setSuggestedPrice(req.getSuggestedPrice());
        job.setAddress(TextUtils.capitalizeFirst(req.getAddress()));
        job.setDepartment(TextUtils.capitalizeFirst(req.getDepartment()));
        job.setMunicipality(TextUtils.capitalizeFirst(req.getMunicipality()));
        job.setLatitude(req.getLatitude());
        job.setLongitude(req.getLongitude());
        job.setStatus("OPEN");
        job.setClientId(uid);
        job.setClientName(user.getName());
        job.setProHourlyRate(req.getProHourlyRate());
        job.setSource(normalizeSource(req.getSource()));
        // Código de verificación de 6 dígitos para iniciar el servicio.
        job.setVerificationCode(String.format("%06d", new SecureRandom().nextInt(1000000)));
        com.galibu.backend.common.PhotoUrlValidator.validatePipeSeparated(
            req.getPhotos(), "Las fotos de la solicitud");
        job.setPhotos(req.getPhotos());
        if (req.getProfessionalId() != null && !req.getProfessionalId().isBlank()) {
            if (uid.equals(req.getProfessionalId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "No puedes asignarte a ti mismo como profesional de tu solicitud");
            }
            User pro = users.findById(req.getProfessionalId()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Profesional no existe"));
            if (!pro.isActive()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Profesional no existe");
            }
            if (!"PROFESSIONAL".equals(pro.getRole()) && !"BOTH".equals(pro.getRole())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El asignado no es profesional");
            }
            lockPairRuleForClient(uid);
            // La oferta directa no la categoriza el cliente (la app usa la
            // categoría del profesional): se bloquea si ya hay cualquier
            // servicio activo con ese profesional, aunque sea de otra categoría.
            if (hasAnyActivePairJob(uid, pro.getId(), null)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, MSG_CLIENT_ALREADY_HIRED_ANY_CATEGORY);
            }
            job.setProfessionalId(pro.getId());
            // No confiar en nombre enviado por el cliente; usar datos verificados del profesional.
            job.setProfessionalName(pro.getName());
            job.setStatus("NEGOTIATING");
        }
        Job saved = jobs.save(job);
        boolean directHire = saved.getProfessionalId() != null && !saved.getProfessionalId().isBlank();
        boolean chatThread = saved.getId() != null && saved.getId().startsWith("chat_");
        if (directHire) {
            chat.postSystemMessage(saved.getId(), "Sistema",
                "🤝 " + user.getName() + " te ha contratado directamente para '" + saved.getTitle()
                    + "'. Pueden acordar el precio y los detalles por el chat.");
            if (!chatThread) {
                notifications.notifyUser(saved.getProfessionalId(), "Nueva contratación directa",
                    "Te han contratado directamente para '" + saved.getTitle() + "'. Revisa la solicitud.", saved.getId());
                chat.invalidateJobCache(saved.getId());
            }
        } else {
            // Nueva solicitud abierta: avisar a profesionales con categoría
            // compatible tras el commit (los pushes FCM van fuera de la tx
            // para no retener la conexión mientras se notifica a cada uno).
            String cat = saved.getCategory() == null ? "" : saved.getCategory().trim().toLowerCase();
            String savedId = saved.getId();
            String savedTitle = saved.getTitle();
            String savedMunicipality = saved.getMunicipality();
            String savedClientId = saved.getClientId();
            Runnable fanOut = () -> {
                for (User pro : users.findActiveByRoleInOrderByNameAsc(List.of("PROFESSIONAL", "BOTH"))) {
                    if (pro.getId().equals(savedClientId)) continue;
                    String proCat = pro.getWorkCategory() == null ? "" : pro.getWorkCategory().trim().toLowerCase();
                    boolean match = cat.isBlank() || proCat.isBlank()
                        || proCat.contains(cat) || cat.contains(proCat);
                    if (match) {
                        notifications.notifyUser(pro.getId(), "Nueva solicitud disponible",
                            "Nueva solicitud: '" + savedTitle + "' en " + savedMunicipality + ".", savedId);
                    }
                }
            };
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        fanOut.run();
                    }
                });
            } else {
                fanOut.run();
            }
        }
        return JobDto.from(saved, uid);
    }

    /**
     * Un profesional se postula a una solicitud publicada. Cada postulación es
     * un job hijo con su propio hilo de chat, de modo que varios profesionales
     * pueden postularse a la vez y el cliente decide con quién continuar.
     */
    @Transactional
    public JobDto apply(String uid, String jobId) {
        // Bloqueo pesimista del padre: serializa postulaciones concurrentes del
        // mismo profesional para que la idempotencia no cree duplicados.
        Job parent = lockOr404(jobId);
        // Reintento sobre una postulación ya creada: responderla tal cual SOLO
        // a sus participantes; a terceros se le aplican las validaciones de
        // abajo (rol/propia solicitud) sin filtrar el DTO.
        if (parent.getParentJobId() != null && !parent.getParentJobId().isBlank()
            && (uid.equals(parent.getClientId()) || uid.equals(parent.getProfessionalId()))) {
            return JobDto.from(parent, uid);
        }
        User pro = findUserOr404(uid);
        if (!"PROFESSIONAL".equals(pro.getRole()) && !"BOTH".equals(pro.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo un profesional puede postularse");
        }
        if (uid.equals(parent.getClientId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No puedes postularte a tu propia solicitud");
        }
        if (!"OPEN".equals(parent.getStatus())
                || (parent.getProfessionalId() != null && !parent.getProfessionalId().isBlank())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La solicitud ya no está disponible");
        }

        // Idempotente: si ya existe una postulación activa, devolverla.
        Job application = null;
        for (Job existing : jobs.findByParentJobIdAndProfessionalId(parent.getId(), uid)) {
            if (!"CANCELLED".equals(existing.getStatus()) && !"COMPLETED".equals(existing.getStatus())) {
                return JobDto.from(existing, uid);
            }
            if ("CANCELLED".equals(existing.getStatus())) {
                application = existing;
            }
        }
        // Un profesional no puede postularse a otra solicitud del mismo cliente
        // y categoría mientras tenga un servicio aceptado o en progreso con él.
        lockPairRuleForClient(parent.getClientId());
        if (hasActivePairJob(parent.getClientId(), uid, parent.getCategory(), null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, MSG_PRO_ALREADY_WORKING);
        }
        // Paywall: sin cuota gratuita disponible ni plan activo no se ofertan
        // servicios nuevos. La postulación existente activa ya retornó arriba.
        subscriptions.assertCanWork(uid);
        boolean reactivated = application != null;
        if (application == null) {
            application = new Job();
            application.setId("app_" + UUID.randomUUID().toString().replace("-", ""));
            application.setCreatedAt(System.currentTimeMillis());
        }

        application.setParentJobId(parent.getId());
        application.setCategory(parent.getCategory());
        application.setTitle(parent.getTitle());
        application.setDescription(parent.getDescription());
        application.setBudgetMin(parent.getBudgetMin());
        application.setAddress(parent.getAddress());
        application.setLatitude(parent.getLatitude());
        application.setLongitude(parent.getLongitude());
        application.setDepartment(parent.getDepartment());
        application.setMunicipality(parent.getMunicipality());
        application.setSuggestedPrice(parent.getSuggestedPrice());
        application.setProHourlyRate(parent.getProHourlyRate());
        application.setPhotos(parent.getPhotos());
        application.setVerificationCode(parent.getVerificationCode());
        application.setSource("APPLICATION");
        application.setClientId(parent.getClientId());
        application.setClientName(parent.getClientName());
        application.setProfessionalId(pro.getId());
        application.setProfessionalName(pro.getName());
        application.setStatus("NEGOTIATING");
        application.setCompletionRating(null);
        application.setCompletionReview(null);
        application.setClientRatingOfPro(null);
        application.setClientReviewOfPro(null);
        application.setProRatingOfClient(null);
        application.setProReviewOfClient(null);
        Job saved = jobs.save(application);

        chat.postSystemMessage(saved.getId(), "Sistema",
            (reactivated ? "📩 " + pro.getName() + " volvió a postularse. " : "📩 " + pro.getName() + " envió su postulación. ")
                + "Pueden acordar el precio y los detalles por el chat.");
        notifications.notifyUser(parent.getClientId(), "Nuevo profesional postulado",
            pro.getName() + " se postuló para '" + parent.getTitle() + "'. Revisa su mensaje en el chat.",
            saved.getId());
        chat.invalidateJobCache(saved.getId());
        chat.invalidateJobCache(parent.getId());
        return JobDto.from(saved, uid);
    }

    /** Compatibilidad con clientes antiguos: postularse es la nueva forma de tomar. */
    @Transactional
    public JobDto acceptJob(String uid, String jobId) {
        return apply(uid, jobId);
    }

    @Transactional
    public JobDto clientAccept(String uid, String jobId) {
        // Bloqueo pesimista de la postulación y del padre: dos aceptaciones
        // concurrentes (misma postulación o hermanas) quedan serializadas y solo
        // una puede asignar profesional a la solicitud padre.
        Job job = lockOr404(jobId);
        if (!uid.equals(job.getClientId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo el cliente puede aceptar al profesional");
        }
        if (!"NEGOTIATING".equals(job.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La solicitud no está en negociación");
        }
        if (job.getProfessionalId() == null || job.getProfessionalId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La solicitud aún no tiene profesional asignado");
        }
        Job parent = null;
        if (job.getParentJobId() != null && !job.getParentJobId().isBlank()) {
            parent = jobs.findByIdForUpdate(job.getParentJobId()).orElse(null);
            if (parent != null && !"OPEN".equals(parent.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ya elegiste a un profesional para esta solicitud");
            }
        }
        // El cliente solo puede contratar al mismo profesional una vez por
        // categoría mientras el servicio anterior siga aceptado o en progreso.
        lockPairRuleForClient(job.getClientId());
        if (hasActivePairJob(job.getClientId(), job.getProfessionalId(), job.getCategory(), job.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, MSG_CLIENT_ALREADY_HIRED);
        }
        // Paywall: este ACCEPTED cuenta como servicio del profesional; sin cuota
        // disponible ni plan activo no se acepta (evita acumular aceptados gratis).
        subscriptions.assertCanWork(job.getProfessionalId());
        job.setStatus("ACCEPTED");
        Job saved = jobs.save(job);
        chat.postSystemMessage(jobId, "Sistema",
            "✅ " + job.getClientName() + " aceptó la propuesta. El profesional puede iniciar el servicio.");
        notifications.notifyUser(job.getProfessionalId(), "Propuesta aceptada",
            "El cliente aceptó tu propuesta para '" + job.getTitle() + "'. Puedes iniciar el servicio.", jobId);

        // La solicitud padre queda cubierta y las demás postulaciones se cierran.
        if (parent != null) {
            // La solicitud padre pasa a mostrar al profesional elegido, igual que
            // una contratación directa ya aceptada (homologa el detalle del cliente).
            parent.setStatus("ASSIGNED");
            parent.setProfessionalId(job.getProfessionalId());
            parent.setProfessionalName(job.getProfessionalName());
            jobs.save(parent);
            for (Job sibling : jobs.findByParentJobIdOrderByCreatedAtDesc(parent.getId())) {
                if (sibling.getId().equals(job.getId())) continue;
                if (!"NEGOTIATING".equals(sibling.getStatus()) && !"ACCEPTED".equals(sibling.getStatus())) continue;
                sibling.setStatus("CANCELLED");
                sibling.setCompletionReview("El cliente eligió a otro profesional");
                jobs.save(sibling);
                chat.postSystemMessage(sibling.getId(), "Sistema",
                    "El cliente eligió a otro profesional para esta solicitud. La postulación quedó cerrada.");
                chat.invalidateJobCache(sibling.getId());
                if (sibling.getProfessionalId() != null && !sibling.getProfessionalId().isBlank()) {
                    notifications.notifyUser(sibling.getProfessionalId(), "Postulación no seleccionada",
                        "El cliente eligió a otro profesional para '" + sibling.getTitle() + "'.", sibling.getId());
                }
            }
        }
        if (parent != null) chat.invalidateJobCache(parent.getId());
        chat.invalidateJobCache(jobId);
        return JobDto.from(saved, uid);
    }

    /**
     * El cliente rechaza una postulación concreta. La solicitud padre sigue
     * abierta para recibir o mantener otras postulaciones; solo se cierra esta
     * conversación (el historial queda visible para el profesional).
     */
    @Transactional
    public JobDto rejectApplication(String uid, String jobId) {
        Job job = lockOr404(jobId);
        if (!uid.equals(job.getClientId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Solo el cliente puede rechazar una postulación");
        }
        if (job.getParentJobId() == null || job.getParentJobId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Solo se pueden rechazar postulaciones de una solicitud publicada");
        }
        if (!"NEGOTIATING".equals(job.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Esta postulación ya no está activa");
        }
        job.setStatus("CANCELLED");
        job.setCompletionReview("El cliente rechazó la postulación");
        Job saved = jobs.save(job);

        chat.postSystemMessage(jobId, "Sistema",
            "El cliente rechazó esta postulación. La conversación quedó cerrada.");
        if (job.getProfessionalId() != null && !job.getProfessionalId().isBlank()) {
            notifications.notifyUser(job.getProfessionalId(), "Postulación rechazada",
                "El cliente rechazó tu postulación para '" + job.getTitle() + "'.", jobId);
        }
        chat.invalidateJobCache(jobId);
        chat.invalidateJobCache(job.getParentJobId());
        return JobDto.from(saved, uid);
    }

    /**
     * El profesional acepta una consulta directa (direct hire): pasa de
     * NEGOTIATING a ACCEPTED. Después podrá iniciar el servicio.
     */
    @Transactional
    public JobDto professionalAccept(String uid, String jobId) {
        Job job = lockOr404(jobId);
        requireAssignedProfessional(uid, job);
        if (!"NEGOTIATING".equals(job.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La solicitud no está en negociación");
        }
        // La consulta/contratación directa no permite convivir con ningún otro
        // servicio activo del mismo par, sin importar la categoría. En una
        // postulación indirecta solo se bloquea la misma categoría.
        lockPairRuleForClient(job.getClientId());
        boolean isDirect = job.getParentJobId() == null || job.getParentJobId().isBlank();
        if (isDirect) {
            if (hasAnyActivePairJob(job.getClientId(), uid, job.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, MSG_PRO_ALREADY_WORKING_ANY_CATEGORY);
            }
        } else if (hasActivePairJob(job.getClientId(), uid, job.getCategory(), job.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, MSG_PRO_ALREADY_WORKING);
        }
        // Paywall: este ACCEPTED cuenta como servicio; exigir cuota o plan activo.
        subscriptions.assertCanWork(uid);
        job.setStatus("ACCEPTED");
        Job saved = jobs.save(job);
        chat.postSystemMessage(jobId, "Sistema",
            "El profesional aceptó la solicitud. Pueden iniciar el servicio cuando llegue.");
        chat.invalidateJobCache(jobId);
        if (job.getParentJobId() != null && !job.getParentJobId().isBlank()) {
            chat.invalidateJobCache(job.getParentJobId());
        }
        notifications.notifyUser(job.getClientId(), "Solicitud aceptada",
            "El profesional aceptó tu solicitud para '" + job.getTitle() + "'.", jobId);
        return JobDto.from(saved, uid);
    }

    @Transactional
    public JobDto cancel(String uid, String jobId, String reason) {
        Job job = lockOr404(jobId);
        requireParticipant(uid, job);
        if ("COMPLETED".equals(job.getStatus()) || "CANCELLED".equals(job.getStatus())
            || "IN_PROGRESS".equals(job.getStatus()) || "EN_PROGRESO".equals(job.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede cancelar un servicio en progreso o ya cerrado");
        }
        if (reason != null && reason.length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El motivo no puede superar 500 caracteres");
        }
        String previousStatus = job.getStatus();
        User actor = findUserOr404(uid);
        job.setStatus("CANCELLED");
        Job saved = jobs.save(job);
        String suffix = reason == null || reason.isBlank() ? "" : ": " + reason.trim();
        chat.postSystemMessage(jobId, "Sistema",
            "⚠️ Este trabajo ha sido cancelado por " + actor.getName() + suffix + ".");
        String otherId = uid.equals(job.getClientId()) ? job.getProfessionalId() : job.getClientId();
        if (otherId != null && !otherId.isBlank()) {
            notifications.notifyUser(otherId, "Servicio cancelado",
                "La solicitud '" + job.getTitle() + "' ha sido cancelada por " + actor.getName() + ".", jobId);
        }

        if (job.getParentJobId() != null && !job.getParentJobId().isBlank()) {
            // Postulación cancelada: si aún no estaba aceptada, la solicitud
            // padre vuelve a estar abierta; si ya había sido elegida, se cierra.
            jobs.findByIdForUpdate(job.getParentJobId()).ifPresent(parent -> {
                if ("ASSIGNED".equals(parent.getStatus())) {
                    if ("ACCEPTED".equals(previousStatus)) {
                        // Se libera la solicitud: vuelve a estar abierta y sin
                        // profesional asignado para recibir nuevas postulaciones.
                        parent.setStatus("OPEN");
                        parent.setProfessionalId(null);
                        parent.setProfessionalName(null);
                    } else {
                        parent.setStatus("CLOSED");
                    }
                    jobs.save(parent);
                }
            });
        } else {
            // Cancelar la solicitud padre cierra todas sus postulaciones activas.
            for (Job child : jobs.findByParentJobIdOrderByCreatedAtDesc(job.getId())) {
                if (!"NEGOTIATING".equals(child.getStatus()) && !"ACCEPTED".equals(child.getStatus())
                        && !"IN_PROGRESS".equals(child.getStatus())) {
                    continue;
                }
                child = jobs.findByIdForUpdate(child.getId()).orElse(null);
                if (child == null) continue;
                child.setStatus("CANCELLED");
                child.setCompletionReview("La solicitud fue cancelada");
                jobs.save(child);
                chat.postSystemMessage(child.getId(), "Sistema",
                    actor.getName() + " canceló la solicitud. La postulación quedó cerrada.");
                chat.invalidateJobCache(child.getId());
                if (child.getProfessionalId() != null && !child.getProfessionalId().isBlank()) {
                    notifications.notifyUser(child.getProfessionalId(), "Solicitud cancelada",
                        "La solicitud '" + child.getTitle() + "' fue cancelada por " + actor.getName() + ".",
                        child.getId());
                }
            }
        }
        chat.invalidateJobCache(jobId);
        if (job.getParentJobId() != null && !job.getParentJobId().isBlank()) chat.invalidateJobCache(job.getParentJobId());
        return JobDto.from(saved, uid);
    }

    @Transactional
    public void delete(String uid, String jobId) {
        Job job = lockOr404(jobId);
        if (!uid.equals(job.getClientId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo el cliente puede eliminar su solicitud");
        }
        if (job.getParentJobId() != null && !job.getParentJobId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Una postulación no se elimina: cancélala para cerrar la conversación.");
        }
        if (jobs.existsByParentJobId(job.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Tienes postulaciones en esta solicitud. Cancélala para cerrar las conversaciones.");
        }
        if ("NEGOTIATING".equals(job.getStatus()) || "ACCEPTED".equals(job.getStatus())
            || "IN_PROGRESS".equals(job.getStatus()) || "COMPLETED".equals(job.getStatus())
            || "ASSIGNED".equals(job.getStatus()) || "CLOSED".equals(job.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "No puedes eliminar una solicitud aceptada, en curso o completada. Cancelarla si ya no la necesitas.");
        }
        jobs.delete(job);
        chat.invalidateJobCache(jobId);
    }

    private void checkStartServiceRateLimit(String uid, String jobId) {
        String key = uid + "::" + jobId;
        long now = System.currentTimeMillis();
        List<Long> attempts = startServiceAttempts.computeIfAbsent(key, k -> new ArrayList<>());
        synchronized (attempts) {
            attempts.removeIf(ts -> now - ts > START_SERVICE_WINDOW_MS);
            if (attempts.size() >= MAX_START_SERVICE_ATTEMPTS) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Demasiados intentos de código. Inténtalo más tarde.");
            }
        }
    }

    private void recordStartServiceFailure(String uid, String jobId) {
        String key = uid + "::" + jobId;
        long now = System.currentTimeMillis();
        List<Long> attempts = startServiceAttempts.computeIfAbsent(key, k -> new ArrayList<>());
        synchronized (attempts) {
            attempts.removeIf(ts -> now - ts > START_SERVICE_WINDOW_MS);
            attempts.add(now);
        }
    }

    private void clearStartServiceFailures(String uid, String jobId) {
        startServiceAttempts.remove(uid + "::" + jobId);
    }

    @Transactional
    public JobDto startService(String uid, String jobId, String verificationCode) {
        // Bloqueo pesimista: evita que dos inicios concurrentes (o un inicio y una
        // cancelación) consuman el mismo código o se pisen el estado.
        Job job = lockOr404(jobId);
        requireAssignedProfessional(uid, job);
        boolean isApplication = job.getParentJobId() != null && !job.getParentJobId().isBlank();
        if (isApplication && !"ACCEPTED".equals(job.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "El cliente debe aceptar tu postulación antes de iniciar el servicio");
        }
        if (!"ACCEPTED".equals(job.getStatus()) && !"NEGOTIATING".equals(job.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo se puede iniciar un servicio aceptado o en negociación");
        }
        // El inicio directo desde NEGOTIATING también entra a IN_PROGRESS: debe
        // respetar la regla de un solo servicio activo por cliente, profesional y categoría.
        // En un servicio directo se bloquea cualquier otro servicio activo del par.
        lockPairRuleForClient(job.getClientId());
        if (isApplication) {
            if (hasActivePairJob(job.getClientId(), uid, job.getCategory(), job.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, MSG_PRO_ALREADY_WORKING);
            }
        } else if (hasAnyActivePairJob(job.getClientId(), uid, job.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, MSG_PRO_ALREADY_WORKING_ANY_CATEGORY);
        }
        // Validar código de verificación de 6 dígitos con límite de intentos.
        checkStartServiceRateLimit(uid, jobId);
        String expectedCode = job.getVerificationCode();
        if (expectedCode == null || !expectedCode.equals(verificationCode)) {
            recordStartServiceFailure(uid, jobId);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Código de verificación inválido");
        }
        // Paywall al iniciar: un direct hire en NEGOTIATING aún no cuenta como
        // servicio (gate previo a contar); uno ya ACCEPTED ya contó al aceptar
        // y solo se bloquea si el acumulado supera la cuota gratuita.
        if ("ACCEPTED".equals(job.getStatus())) {
            subscriptions.assertCanStartCountedService(uid);
        } else {
            subscriptions.assertCanWork(uid);
        }
        clearStartServiceFailures(uid, jobId);
        job.setStatus("IN_PROGRESS");
        job.setCounterOfferSender(null);
        // El código es de un solo uso: al validarlo se consume y no vuelve a
        // exponerse ni puede reutilizarse.
        job.setVerificationCode(null);
        Job saved = jobs.save(job);
        String parentId = job.getParentJobId();
        if (parentId != null && !parentId.isBlank()) {
            jobs.findByIdForUpdate(parentId).ifPresent(parent -> {
                parent.setVerificationCode(null);
                jobs.save(parent);
            });
        }
        chat.postSystemMessage(jobId, "Sistema",
            "¡El profesional inició el servicio! El trabajo está en progreso.");
        chat.invalidateJobCache(jobId);
        if (job.getParentJobId() != null && !job.getParentJobId().isBlank()) chat.invalidateJobCache(job.getParentJobId());
        notifications.notifyUser(job.getClientId(), "Servicio iniciado",
            "El profesional ha comenzado el trabajo '" + job.getTitle() + "'.", jobId);
        return JobDto.from(saved, uid);
    }

    private void incrementCompletedJobs(String uid) {
        if (uid == null || uid.isBlank()) {
            return;
        }
        // Lock pesimista: dos finalizaciones concurrentes del mismo usuario no
        // deben perder incrementos del contador.
        users.findByIdForUpdate(uid).ifPresent(u -> {
            u.setCompletedJobs(u.getCompletedJobs() + 1);
            users.save(u);
        });
    }

    @Transactional
    public JobDto finishService(String uid, String jobId, Integer stars, String comment) {
        // Bloqueo pesimista: serializa cierres/calificaciones concurrentes de la
        // misma solicitud (cliente y profesional a la vez).
        Job job = lockOr404(jobId);
        if ("COMPLETED".equals(job.getStatus())) {
            // Cliente y profesional pueden dejar su propia calificación tras
            // completar; no pueden repetir la acción que finaliza el servicio.
            requireParticipant(uid, job);
        } else {
            // Solo el profesional asignado puede cerrar/finalizar el servicio.
            requireAssignedProfessional(uid, job);
        }
        if (job.getProfessionalId() == null || job.getProfessionalId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La solicitud aún no tiene profesional asignado");
        }
        // La calificación es opcional: se registra solo si llega un valor 1-5.
        boolean shouldRate = stars != null && stars >= 1 && stars <= 5;
        // El servicio se cierra una sola vez: si el otro participante ya lo
        // finalizó, este segundo cierre solo registra su calificación (sin
        // repetir mensajes de sistema ni notificaciones).
        if ("COMPLETED".equals(job.getStatus())) {
            if (shouldRate) {
                rateIgnoringDuplicates(uid, jobId, stars, comment);
            }
            return JobDto.from(job, uid);
        }
        if (!"COMPLETED".equals(job.getStatus()) && !"IN_PROGRESS".equals(job.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Solo se puede finalizar un servicio en progreso");
        }
        job.setStatus("COMPLETED");
        job.setCounterOfferSender(null);
        jobs.save(job);
        incrementCompletedJobs(job.getProfessionalId());
        incrementCompletedJobs(job.getClientId());
        closeParentIfApplication(job);
        chat.postSystemMessage(jobId, "Sistema",
            "¡Servicio finalizado! Ya puedes calificar el trabajo realizado.");
        notifications.notifyUser(job.getClientId(), "Servicio finalizado",
            "El trabajo '" + job.getTitle() + "' ha sido finalizado. Califica al profesional.", jobId);
        if (job.getProfessionalId() != null) {
            notifications.notifyUser(job.getProfessionalId(), "Servicio finalizado",
                "El trabajo '" + job.getTitle() + "' ha sido finalizado. Califica al cliente.", jobId);
        }
        // Calificación de quien finaliza (cliente o profesional) en la misma operación.
        if (shouldRate) {
            rateIgnoringDuplicates(uid, jobId, stars, comment);
        }
        chat.invalidateJobCache(jobId);
        if (job.getParentJobId() != null && !job.getParentJobId().isBlank()) chat.invalidateJobCache(job.getParentJobId());
        return JobDto.from(job, uid);
    }

    /**
     * Registra la calificación de quien cierra el servicio. Si ya había
     * calificado (reintento), el conflicto se ignora: la operación es idempotente.
     */
    private void rateIgnoringDuplicates(String uid, String jobId, int stars, String comment) {
        try {
            ratingService.rate(uid, jobId,
                new com.galibu.backend.ratings.dto.CreateRatingRequest(stars, comment));
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode() != HttpStatus.CONFLICT) {
                throw ex;
            }
        }
    }

    /** Cuando se completa una postulación, la solicitud padre queda cerrada. */
    private void closeParentIfApplication(Job child) {
        if (child.getParentJobId() == null || child.getParentJobId().isBlank()) {
            return;
        }
        jobs.findByIdForUpdate(child.getParentJobId()).ifPresent(parent -> {
            if ("ASSIGNED".equals(parent.getStatus())) {
                parent.setStatus("CLOSED");
                jobs.save(parent);
            }
        });
    }

    /**
     * No se permite una solicitud activa con igual categoría y ubicación
     * (departamento + municipio + dirección, insensible a mayúsculas).
     * Otra dirección con igual categoría sí se permite. Las cerradas
     * (COMPLETED/CANCELLED) no bloquean.
     */
    private void rejectDuplicateActiveRequest(String uid, CreateJobRequest req) {
        // Los hilos de chat de consulta no son solicitudes de servicio: se
        // crean aunque exista una solicitud activa en la misma ubicación.
        if (req.getId() != null && req.getId().startsWith("chat_")) {
            return;
        }
        for (Job j : jobs.findByClientIdOrderByCreatedAtDesc(uid)) {
            // Las postulaciones heredan la ubicación del padre: no cuentan como
            // solicitudes propias para el control de duplicados.
            if (j.getParentJobId() != null && !j.getParentJobId().isBlank()) {
                continue;
            }
            if ("COMPLETED".equals(j.getStatus()) || "CANCELLED".equals(j.getStatus())
                    || "CLOSED".equals(j.getStatus())) {
                continue;
            }
            if (req.getCategory() != null && req.getCategory().equalsIgnoreCase(j.getCategory())
                    && norm(req.getDepartment()).equals(norm(j.getDepartment()))
                    && norm(req.getMunicipality()).equals(norm(j.getMunicipality()))
                    && norm(req.getAddress()).equals(norm(j.getAddress()))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ya tienes una solicitud activa con esta ubicación y categoría");
            }
        }
    }

    /**
     * Regla de negocio: un cliente y un profesional solo pueden tener un
     * servicio ACCEPTED/IN_PROGRESS en la misma categoría a la vez. Otra
     * categoría sí puede convivir y, al cerrarse el servicio, se libera.
     * Se bloquea la fila del cliente para serializar transiciones concurrentes.
     */
    private void lockPairRuleForClient(String clientId) {
        if (clientId != null && !clientId.isBlank()) {
            users.findByIdForUpdate(clientId);
        }
    }

    private boolean hasActivePairJob(String clientId, String professionalId, String category, String excludeJobId) {
        if (clientId == null || clientId.isBlank() || professionalId == null || professionalId.isBlank()) {
            return false;
        }
        String wanted = norm(category);
        for (Job j : jobs.findByClientIdAndProfessionalIdAndStatusIn(clientId, professionalId, ACTIVE_PAIR_STATUSES)) {
            if (excludeJobId != null && excludeJobId.equals(j.getId())) {
                continue;
            }
            if (norm(j.getCategory()).equals(wanted)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasAnyActivePairJob(String clientId, String professionalId, String excludeJobId) {
        if (clientId == null || clientId.isBlank() || professionalId == null || professionalId.isBlank()) {
            return false;
        }
        for (Job j : jobs.findByClientIdAndProfessionalIdAndStatusIn(clientId, professionalId, ACTIVE_PAIR_STATUSES)) {
            if (excludeJobId != null && excludeJobId.equals(j.getId())) {
                continue;
            }
            return true;
        }
        return false;
    }

    private String norm(String value) {
        return value == null ? "" : value.trim().toLowerCase();
    }

    private String normalizeSource(String value) {
        if (value == null) {
            return "PUBLISH";
        }
        String upper = value.trim().toUpperCase();
        if ("DIRECTORY".equals(upper)) {
            return "DIRECTORY";
        }
        return "PUBLISH";
    }

    private String resolveJobId(String requestedId) {        if (requestedId != null && requestedId.matches("[A-Za-z0-9_-]{1,64}")) {
            if (!jobs.existsById(requestedId)) {
                return requestedId;
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El ID de solicitud ya existe");
        }
        return "job_" + UUID.randomUUID().toString().replace("-", "");
    }

    private Job findOr404(String jobId) {        return jobs.findById(jobId).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Solicitud no existe"));
    }

    /** Igual que findOr404 pero con bloqueo pesimista de la fila (SELECT ... FOR UPDATE). */
    private Job lockOr404(String jobId) {
        return jobs.findByIdForUpdate(jobId).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Solicitud no existe"));
    }

    private User findUserOr404(String uid) {
        return users.findById(uid).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no existe"));
    }

    private boolean isPublic(Job job) {
        if ("OPEN".equals(job.getStatus())) {
            return true;
        }
        return "NEGOTIATING".equals(job.getStatus())
            && (job.getProfessionalId() == null || job.getProfessionalId().isBlank());
    }

    private void requireParticipant(String uid, Job job) {
        if (!uid.equals(job.getClientId()) && !uid.equals(job.getProfessionalId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No participas en esta solicitud");
        }
    }

    private void requireAssignedProfessional(String uid, Job job) {
        if (job.getProfessionalId() == null || !uid.equals(job.getProfessionalId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo el profesional asignado puede hacerlo");
        }
    }

    private List<JobDto> toDto(List<Job> list, String viewerId) {
        return list.stream().map(j -> JobDto.from(j, viewerId)).toList();
    }
}
