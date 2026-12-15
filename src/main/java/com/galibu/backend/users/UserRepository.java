package com.galibu.backend.users;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, String> {

    Optional<User> findByEmail(String email);

    /**
     * Lectura con lock pesimista de la fila del usuario: serializa los
     * read-modify-write de dinero/suscripción/calificación entre sí.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") String id);

    /**
     * Directorio público: solo cuentas activas. Una cuenta desactivada o
     * anonimizada no debe seguir apareciendo como profesional disponible.
     */
    @Query("select u from User u where u.role in :roles and u.accountStatus = 'ACTIVE' "
        + "order by u.name asc")
    List<User> findActiveByRoleInOrderByNameAsc(@Param("roles") java.util.Collection<String> roles);

    @Query("select u from User u where u.role in :roles and u.accountStatus = 'ACTIVE' "
        + "order by u.name asc")
    List<User> findActiveByRoleInOrderByNameAsc(
        @Param("roles") java.util.Collection<String> roles,
        org.springframework.data.domain.Pageable pageable);

    List<User> findByAccountStatusAndPurgeAtLessThanEqual(String accountStatus, long now);

    /** Versión del perfil propio (cambia al editar datos, plan o calificación). */
    @Query("select max(u.updatedAt) from User u where u.id = :uid")
    Long maxUpdatedForUser(@Param("uid") String uid);

    /** Versión del directorio de profesionales. */
    @Query("select max(u.updatedAt) from User u "
        + "where u.role in ('PROFESSIONAL', 'BOTH') and u.accountStatus = 'ACTIVE'")
    Long maxUpdatedProfessionals();
}
