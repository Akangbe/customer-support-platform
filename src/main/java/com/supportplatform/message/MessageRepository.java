package com.supportplatform.message;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MessageRepository extends JpaRepository<Message, UUID> {

    Page<Message> findAllByTenantIdAndConversationId(UUID tenantId, UUID conversationId, Pageable pageable);

    Optional<Message> findByTenantIdAndWaMessageId(UUID tenantId, String waMessageId);

    boolean existsByTenantIdAndWaMessageId(UUID tenantId, String waMessageId);

    Optional<Message> findByIdAndTenantId(UUID id, UUID tenantId);

    /** Outbound rows the sender poller should attempt now (whatsapp-domain.md §6). */
    @Query("""
            SELECT m FROM Message m
            WHERE m.direction = com.supportplatform.message.MessageDirection.OUTBOUND
              AND m.status = com.supportplatform.message.MessageStatus.PENDING
              AND (m.nextAttemptAt IS NULL OR m.nextAttemptAt <= :now)
            ORDER BY m.createdAt
            """)
    List<Message> findSendable(@Param("now") Instant now, Pageable pageable);

    /** The earliest backed-off outbound retry still in the future — what the next wake-up is timed to. */
    @Query("""
            SELECT min(m.nextAttemptAt) FROM Message m
            WHERE m.direction = com.supportplatform.message.MessageDirection.OUTBOUND
              AND m.status = com.supportplatform.message.MessageStatus.PENDING
              AND m.nextAttemptAt > :now
            """)
    Optional<Instant> findNextRetryAt(@Param("now") Instant now);

    /** When a person on the team last wrote in this conversation; the bot's own messages have no sender. */
    @Query("""
            SELECT max(m.createdAt) FROM Message m
            WHERE m.tenantId = :tenantId AND m.conversationId = :conversationId
              AND m.direction = com.supportplatform.message.MessageDirection.OUTBOUND
              AND m.senderUserId IS NOT NULL
            """)
    Optional<Instant> findLastStaffMessageAt(@Param("tenantId") UUID tenantId, @Param("conversationId") UUID conversationId);

    @Query("""
            SELECT m FROM Message m
            WHERE m.tenantId = :tenantId AND m.conversationId = :conversationId
              AND m.direction = com.supportplatform.message.MessageDirection.OUTBOUND
              AND m.createdAt > :after
            ORDER BY m.createdAt ASC
            """)
    List<Message> findOutboundSince(@Param("tenantId") UUID tenantId, @Param("conversationId") UUID conversationId,
                                    @Param("after") Instant after);

    @Query("""
            SELECT m FROM Message m
            WHERE m.tenantId = :tenantId AND m.conversationId = :conversationId
              AND m.direction = com.supportplatform.message.MessageDirection.INBOUND
              AND m.createdAt > :after
            ORDER BY m.createdAt ASC
            """)
    List<Message> findInboundSince(@Param("tenantId") UUID tenantId, @Param("conversationId") UUID conversationId,
                                   @Param("after") Instant after);
}
