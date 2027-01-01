package com.galibu.backend.jobs;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobRepository extends JpaRepository<Job, String> {

    List<Job> findByClientIdOrderByCreatedAtDesc(String clientId);

    List<Job> findByProfessionalIdOrderByCreatedAtDesc(String professionalId);

    List<Job> findByStatusOrderByCreatedAtDesc(String status);

    List<Job> findByStatusInOrderByCreatedAtDesc(Collection<String> statuses);

    List<Job> findByParentJobIdOrderByCreatedAtDesc(String parentJobId);

    List<Job> findByParentJobIdAndProfessionalId(String parentJobId, String professionalId);

    List<Job> findByClientIdAndProfessionalIdAndStatusIn(String clientId, String professionalId,
        Collection<String> statuses);

    boolean existsByParentJobId(String parentJobId);

    /**
     * Servicios que consumen la cuota gratuita del profesional. Se cuentan los
     * trabajos que llegaron a estar aceptados, no solo los completados, para que
     * nadie acumule ofertas aceptadas sin plan.
     */
    @Query("select count(j) from Job j where j.professionalId = :uid and j.status in :statuses")
    long countServicesByProfessionalId(@Param("uid") String uid,
        @Param("statuses") Collection<String> statuses);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from Job j where j.id = :id")
    java.util.Optional<Job> findByIdForUpdate(@Param("id") String id);

    List<Job> findByClientIdOrProfessionalIdOrderByCreatedAtDesc(String clientId, String professionalId);

    boolean existsByClientIdAndProfessionalId(String clientId, String professionalId);

    /** Versión de los trabajos propios del usuario (para el sondeo de sincronización). */
    @Query("select max(j.updatedAt) from Job j "
        + "where j.clientId = :uid or j.professionalId = :uid")
    Long maxUpdatedForUser(@Param("uid") String uid);

    /** Versión del tablero público: cualquier cambio en una solicitud visible. */
    @Query("select max(j.updatedAt) from Job j "
        + "where j.status in ('OPEN', 'NEGOTIATING')")
    Long maxUpdatedPublic();

    /**
     * Trabajos en curso del usuario (como cliente o como profesional). Consulta explícita
     * porque en un método derivado el OR se evaluaría antes que el AND del estado.
     */
    @Query("select count(j) from Job j where (j.clientId = :uid or j.professionalId = :uid) "
        + "and j.status in :statuses")
    long countActiveForUser(@Param("uid") String uid, @Param("statuses") Collection<String> statuses);

    /**
     * Anonimiza los datos personales del usuario en sus trabajos como cliente.
     * No borra el job: la contraparte conserva su historial. Se eliminan el
     * nombre, la dirección exacta, coordenadas y los textos de reseña.
     */
    @Modifying
    @Query("update Job j set j.clientName = :name, j.address = null, "
        + "j.latitude = 0.0, j.longitude = 0.0, j.clientReviewOfPro = null, "
        + "j.proReviewOfClient = null where j.clientId = :uid")
    int anonymizeAsClient(@Param("uid") String uid, @Param("name") String name);

    /** Anonimiza nombre y reseñas del usuario en sus trabajos como profesional. */
    @Modifying
    @Query("update Job j set j.professionalName = :name, "
        + "j.clientReviewOfPro = null, j.proReviewOfClient = null "
        + "where j.professionalId = :uid")
    int anonymizeAsProfessional(@Param("uid") String uid, @Param("name") String name);

    /** Borra las fotos de los trabajos del usuario (privacidad al anonimizar). */
    @Modifying
    @Query("update Job j set j.photos = null where j.clientId = :uid")
    int clearPhotosAsClient(@Param("uid") String uid);

    /** Borra las fotos de los trabajos del usuario como profesional. */
    @Modifying
    @Query("update Job j set j.photos = null where j.professionalId = :uid")
    int clearPhotosAsProfessional(@Param("uid") String uid);
}
