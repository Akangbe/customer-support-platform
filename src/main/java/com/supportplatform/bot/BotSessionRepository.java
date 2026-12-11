package com.supportplatform.bot;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface BotSessionRepository extends JpaRepository<BotSession, UUID> {

    Optional<BotSession> findByTenantIdAndConversationId(UUID tenantId, UUID conversationId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM BotSession s WHERE s.tenantId = :tenantId AND s.conversationId = :conversationId")
    void deleteForConversation(@Param("tenantId") UUID tenantId, @Param("conversationId") UUID conversationId);
}
