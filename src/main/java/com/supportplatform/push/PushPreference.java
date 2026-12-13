package com.supportplatform.push;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/** What one person wants to be notified about. Having no row means everything. */
@Entity
@Table(name = "push_preference")
public class PushPreference {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "assigned_messages", nullable = false)
    private boolean assignedMessages;

    @Column(name = "unassigned_messages", nullable = false)
    private boolean unassignedMessages;

    @Column(name = "chat_assigned", nullable = false)
    private boolean chatAssigned;

    @Column(name = "bot_handoff", nullable = false)
    private boolean botHandoff;

    @Column(name = "payment_received", nullable = false)
    private boolean paymentReceived;

    protected PushPreference() {
    }

    UUID getUserId() { return userId; }

    PushChoices choices() {
        return new PushChoices(assignedMessages, unassignedMessages, chatAssigned, botHandoff, paymentReceived);
    }
}
