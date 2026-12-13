package com.supportplatform.push;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Transactional
public interface PushPreferenceRepository extends JpaRepository<PushPreference, UUID> {

    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO push_preference (user_id, tenant_id, assigned_messages, unassigned_messages, chat_assigned,
                                         bot_handoff, payment_received)
            VALUES (:userId, :tenantId, :#{#c.assignedMessages}, :#{#c.unassignedMessages}, :#{#c.chatAssigned},
                    :#{#c.botHandoff}, :#{#c.paymentReceived})
            ON CONFLICT (user_id) DO UPDATE SET
                assigned_messages = EXCLUDED.assigned_messages, unassigned_messages = EXCLUDED.unassigned_messages,
                chat_assigned = EXCLUDED.chat_assigned, bot_handoff = EXCLUDED.bot_handoff,
                payment_received = EXCLUDED.payment_received, updated_at = now()
            """)
    void save(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId, @Param("c") PushChoices choices);
}
