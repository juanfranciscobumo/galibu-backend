package com.galibu.backend.users;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, String> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    List<User> findByRoleInOrderByNameAsc(java.util.Collection<String> roles);

    /** Versión del perfil propio (cambia al editar datos, plan o calificación). */
    @Query("select max(u.updatedAt) from User u where u.id = :uid")
    Long maxUpdatedForUser(@Param("uid") String uid);

    /** Versión del directorio de profesionales. */
    @Query("select max(u.updatedAt) from User u "
        + "where u.role in ('PROFESSIONAL', 'BOTH')")
    Long maxUpdatedProfessionals();
}
