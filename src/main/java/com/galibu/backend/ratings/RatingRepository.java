package com.galibu.backend.ratings;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RatingRepository extends JpaRepository<Rating, Long> {

    boolean existsByJobIdAndRaterId(String jobId, String raterId);

    /** Suprime el texto libre de calificaciones dadas o recibidas; conserva las estrellas. */
    @Modifying
    @Query("update Rating r set r.comment = null where r.raterId = :uid or r.ratedId = :uid")
    int anonymizeCommentsForUser(@Param("uid") String uid);

    List<Rating> findByJobIdOrderByCreatedAtDesc(String jobId);

    List<Rating> findByRatedIdOrderByCreatedAtDesc(String ratedId);
}
