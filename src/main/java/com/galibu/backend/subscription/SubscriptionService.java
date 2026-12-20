package com.galibu.backend.subscription;

import com.galibu.backend.jobs.JobRepository;
import com.galibu.backend.monitor.AppConfigService;
import com.galibu.backend.subscription.dto.SubscriptionDto;
import com.galibu.backend.users.User;
import com.galibu.backend.users.UserRepository;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Plan del profesional.
 *
 * Modelo: el cliente nunca paga. El profesional puede completar sus primeros
 * {@value #FREE_SERVICES} servicios sin suscribirse. A partir del siguiente
 * necesita un plan Pro activo. Un "servicio" es un trabajo que llegó a ser
 * aceptado (ACCEPTED, IN_PROGRESS o COMPLETED): así nadie puede acumular
 * ofertas aceptadas sin plan y luego reclamar servicios gratis ilimitados.
 */
@Service
public class SubscriptionService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionService.class);

    public static final int FREE_SERVICES = 3;

    public static final String PLAN_MONTHLY = "MONTHLY";
    public static final String PLAN_YEARLY = "YEARLY";

    public static final double MONTHLY_PRICE = 29900.0;
    public static final double YEARLY_PRICE = 299000.0;

    private static final long DAY_MS = 24L * 60L * 60L * 1000L;

    /** Trabajos que consumen la cuota gratuita. */
    private static final List<String> SERVICE_STATUSES =
        List.of("ACCEPTED", "IN_PROGRESS", "COMPLETED");

    private final UserRepository users;
    private final JobRepository jobs;
    private final SubscriptionRepository subscriptions;
    private final AppConfigService appConfig;

    public SubscriptionService(
        UserRepository users,
        JobRepository jobs,
        SubscriptionRepository subscriptions,
        AppConfigService appConfig
    ) {
        this.users = users;
        this.jobs = jobs;
        this.subscriptions = subscriptions;
        this.appConfig = appConfig;
    }

    @Transactional
    public SubscriptionDto me(String uid) {
        User user = findOr404(uid);
        refreshExpiry(user);
        return toDto(user, usedServices(uid));
    }

    /**
     * Gate que se aplica antes de que el profesional tome un servicio nuevo
     * (ofertar, aceptar una contratación directa o ser aceptado por el cliente):
     * el trabajo aún no cuenta en {@link #usedServices} porque cuenta desde
     * ACCEPTED, así que el chequeo va antes de esa transición. Lanza 402 para
     * que la app abra el paywall.
     */
    @Transactional
    public void assertCanWork(String uid) {
        User user = findOr404(uid);
        refreshExpiry(user);
        assertProfessionalNotBlocked(user);
        if (hasActiveAccess(user)) {
            return;
        }
        int used = usedServices(uid);
        if (used < FREE_SERVICES) {
            return;
        }
        throw paymentRequired();
    }

    /**
     * Gate al iniciar un servicio que ya pasó a ACCEPTED (y por tanto ya cuenta
     * en {@link #usedServices}). Iniciar el trabajo dentro de la cuota gratuita
     * está permitido; solo se bloquea si el acumulado supera la cuota, es decir,
     * aceptaciones acumuladas por encima de lo gratis (p. ej. previas a este gate).
     */
    @Transactional
    public void assertCanStartCountedService(String uid) {
        User user = findOr404(uid);
        refreshExpiry(user);
        assertProfessionalNotBlocked(user);
        if (hasActiveAccess(user)) {
            return;
        }
        if (usedServices(uid) <= FREE_SERVICES) {
            return;
        }
        throw paymentRequired();
    }

    private void assertProfessionalNotBlocked(User user) {
        if (user.isProfessionalBlocked()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Tu capacidad profesional está suspendida. Contacta a soporte.");
        }
    }

    private ResponseStatusException paymentRequired() {
        return new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED,
            "Usaste tus " + FREE_SERVICES + " servicios gratis. Activa Bues Pro "
                + "para seguir tomando trabajos.");
    }

    /** Variante sin excepción para validaciones internas (ej. aceptar una oferta). */
    @Transactional
    public boolean canWork(String uid) {
        User user = findOr404(uid);
        refreshExpiry(user);
        return hasActiveAccess(user) || usedServices(uid) < FREE_SERVICES;
    }

    public int usedServices(String uid) {
        return (int) jobs.countServicesByProfessionalId(uid, SERVICE_STATUSES);
    }

    /**
     * Activa (o extiende) el plan Pro tras confirmar el pago en Bold. Si el
     * usuario ya tenía acceso vigente, el nuevo periodo se suma al final.
     */
    @Transactional
    public SubscriptionDto activate(String uid, String plan, String boldOrderId, double amount) {
        String normalizedPlan = normalizePlan(plan);
        User user = users.findByIdForUpdate(uid).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no existe"));
        double expectedAmount = priceForUser(user, normalizedPlan);
        if (Math.abs(amount - expectedAmount) > 0.0001) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "El importe pagado no coincide con el plan Bues Pro.");
        }
        if (boldOrderId != null
            && subscriptions.findByBoldOrderId(boldOrderId).isPresent()) {
            // Idempotente: el polling y el webhook pueden confirmar el mismo pago.
            return me(uid);
        }
        refreshExpiry(user);
        long now = System.currentTimeMillis();
        long base = hasActiveAccess(user) && user.getSubscriptionExpiresAt() != null
            ? user.getSubscriptionExpiresAt()
            : now;
        long period = PLAN_YEARLY.equals(normalizedPlan) ? 365L * DAY_MS : 30L * DAY_MS;
        long expiresAt = base + period;

        user.setSubscriptionPlan("PRO");
        user.setSubscriptionStatus("ACTIVE");
        user.setSubscriptionExpiresAt(expiresAt);
        users.save(user);

        Subscription subscription = new Subscription();
        subscription.setId("sub_" + UUID.randomUUID().toString().replace("-", ""));
        subscription.setUserId(uid);
        subscription.setPlan(normalizedPlan);
        subscription.setStatus("ACTIVE");
        subscription.setAmount(amount);
        subscription.setStartedAt(now);
        subscription.setExpiresAt(expiresAt);
        subscription.setBoldOrderId(boldOrderId);
        subscriptions.save(subscription);

        log.info("Suscripción activada user={} plan={} expiresAt={} order={}",
            uid, normalizedPlan, expiresAt, boldOrderId);
        return toDto(user, usedServices(uid));
    }

    @Transactional
    public SubscriptionDto cancel(String uid) {
        User user = findOr404(uid);
        refreshExpiry(user);
        if (!hasActiveAccess(user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "No tienes una suscripción activa.");
        }
        // Cancelar no quita el acceso ya pagado: el plan sigue vigente hasta el
        // final del periodo y luego expira solo.
        user.setSubscriptionStatus("CANCELLED");
        users.save(user);
        log.info("Suscripción cancelada user={} expiresAt={}", uid, user.getSubscriptionExpiresAt());
        return toDto(user, usedServices(uid));
    }

    public static double priceFor(String plan) {
        return PLAN_YEARLY.equals(normalizePlanStatic(plan)) ? YEARLY_PRICE : MONTHLY_PRICE;
    }

    /** Precio vigente para un usuario: override especial o precio global de configuración. */
    public double priceForUserId(String uid, String plan) {
        return priceForUser(findOr404(uid), normalizePlan(plan));
    }

    public double priceForUser(User user, String plan) {
        String normalizedPlan = normalizePlan(plan);
        Double custom = PLAN_YEARLY.equals(normalizedPlan)
            ? user.getCustomYearlyPrice() : user.getCustomMonthlyPrice();
        if (custom != null && custom > 0) {
            return custom;
        }
        return globalPrice(normalizedPlan);
    }

    private double globalPrice(String normalizedPlan) {
        boolean yearly = PLAN_YEARLY.equals(normalizedPlan);
        return appConfig.getDouble(
            yearly ? "subscription.yearlyPrice" : "subscription.monthlyPrice",
            yearly ? YEARLY_PRICE : MONTHLY_PRICE);
    }

    private static String normalizePlanStatic(String plan) {
        String upper = plan == null ? "" : plan.trim().toUpperCase();
        if (PLAN_YEARLY.equals(upper)) {
            return PLAN_YEARLY;
        }
        if (PLAN_MONTHLY.equals(upper)) {
            return PLAN_MONTHLY;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
            "Plan inválido (MONTHLY o YEARLY).");
    }

    private String normalizePlan(String plan) {
        return normalizePlanStatic(plan);
    }

    private boolean hasActiveAccess(User user) {
        Long expiresAt = user.getSubscriptionExpiresAt();
        if (expiresAt == null || expiresAt <= System.currentTimeMillis()) {
            return false;
        }
        return "ACTIVE".equals(user.getSubscriptionStatus())
            || "CANCELLED".equals(user.getSubscriptionStatus());
    }

    private void refreshExpiry(User user) {
        Long expiresAt = user.getSubscriptionExpiresAt();
        if (expiresAt != null
            && expiresAt <= System.currentTimeMillis()
            && !"EXPIRED".equals(user.getSubscriptionStatus())
            && !"NONE".equals(user.getSubscriptionStatus())) {
            user.setSubscriptionStatus("EXPIRED");
            user.setSubscriptionPlan("FREE");
            users.save(user);
        }
    }

    /**
     * Inicio del periodo pagado vigente. El vencimiento es el fin del último
     * periodo comprado (los renovaciones se suman al final), así que restarle
     * la duración del último plan da el inicio de ese periodo.
     */
    private Long periodStart(User user) {
        Long expiresAt = user.getSubscriptionExpiresAt();
        if (expiresAt == null) {
            return null;
        }
        String plan = subscriptions.findFirstByUserIdOrderByCreatedAtDesc(user.getId())
            .map(Subscription::getPlan)
            .orElse(PLAN_MONTHLY);
        long period = PLAN_YEARLY.equals(plan) ? 365L * DAY_MS : 30L * DAY_MS;
        return expiresAt - period;
    }

    private SubscriptionDto toDto(User user, int used) {
        boolean active = hasActiveAccess(user);
        int remaining = Math.max(0, FREE_SERVICES - used);
        return new SubscriptionDto(
            active ? "PRO" : "FREE",
            user.getSubscriptionStatus(),
            user.getSubscriptionExpiresAt(),
            active ? periodStart(user) : null,
            active,
            active || remaining > 0,
            FREE_SERVICES,
            used,
            remaining,
            priceForUser(user, PLAN_MONTHLY),
            priceForUser(user, PLAN_YEARLY)
        );
    }

    private User findOr404(String uid) {
        return users.findById(uid).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no existe"));
    }
}
