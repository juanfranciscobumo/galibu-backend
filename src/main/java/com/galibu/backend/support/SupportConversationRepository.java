package com.galibu.backend.support;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SupportConversationRepository extends JpaRepository<SupportConversation, String> {

    Optional<SupportConversation> findByUserIdAndKind(String userId, String kind);

    List<SupportConversation> findAllByUserId(String userId);

    void deleteByUserId(String userId);

    List<SupportConversation> findAllByOrderByLastMessageAtDesc();

    @Query("select coalesce(sum(c.unreadForMonitor), 0) from SupportConversation c")
    long sumUnreadForMonitor();
}
