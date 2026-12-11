package com.galibu.backend.chat;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, String> {

    List<ChatMessage> findByJobIdOrderByTimestampAsc(String jobId);

    @Modifying
    @Query("update ChatMessage c set c.read = true where c.jobId = :jobId and c.senderId <> :uid")
    int markRead(@Param("jobId") String jobId, @Param("uid") String uid);

    @Modifying
    @Query("update ChatMessage c set c.senderName = :name where c.senderId = :uid")
    int anonymizeSenderName(@Param("uid") String uid, @Param("name") String name);

    /**
     * No leídos por conversación para un usuario, en una sola consulta.
     * Solo cuenta chats de solicitudes donde el usuario es cliente o profesional.
     */
    @Query("""
        select c.jobId as jobId, count(c) as total
        from ChatMessage c, Job j
        where c.jobId = j.id
          and c.read = false
          and c.senderId <> :uid
          and (j.clientId = :uid or j.professionalId = :uid)
        group by c.jobId
        """)
    List<UnreadCountView> countUnreadByJob(@Param("uid") String uid);

    interface UnreadCountView {
        String getJobId();

        long getTotal();
    }

    /**
     * Versión de las conversaciones del usuario: timestamp del último mensaje
     * en cualquiera de sus solicitudes. Si no hay mensajes, devuelve 0.
     */
    @Query("""
        select max(c.timestamp)
        from ChatMessage c, Job j
        where c.jobId = j.id and (j.clientId = :uid or j.professionalId = :uid)
        """)
    Long maxTimestampForUser(@Param("uid") String uid);
}
