package com.supportplatform.conversation;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {
    Optional<Conversation> findByIdAndTenantId(UUID id, UUID tenantId);

    Page<Conversation> findAllByTenantId(UUID tenantId, Pageable pageable);

    Page<Conversation> findAllByTenantIdAndStatus(UUID tenantId, ConversationStatus status, Pageable pageable);

    List<Conversation> findAllByTenantIdAndAssignedAgentIdAndStatus(UUID tenantId, UUID assignedAgentId, ConversationStatus status);

    Optional<Conversation> findFirstByTenantIdAndCustomerIdAndStatusIn(UUID tenantId, UUID customerId, List<ConversationStatus> statuses);

    Optional<Conversation> findFirstByTenantIdAndCustomerIdAndStatusOrderByClosedAtDesc(UUID tenantId, UUID customerId, ConversationStatus status);

    /** The customer's latest inbound message across all their conversations; null if they never wrote. */
    @Query("select max(c.lastInboundAt) from Conversation c where c.tenantId = :tenantId and c.customerId = :customerId")
    Instant findLatestInboundAt(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId);
}
