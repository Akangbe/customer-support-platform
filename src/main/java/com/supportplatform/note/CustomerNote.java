package com.supportplatform.note;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.UUID;

/**
 * What staff write about a customer for each other. Never sent to the
 * customer. It belongs to the customer, not to a conversation, so it
 * outlives the chat it was written from.
 */
@Entity
@Table(name = "customer_note")
@EntityListeners(AuditingEntityListener.class)
public class CustomerNote {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "conversation_id")
    private UUID conversationId;

    @Column(name = "author_id", nullable = false)
    private UUID authorId;

    @Column(nullable = false, length = 4000)
    private String body;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected CustomerNote() {
    }

    public CustomerNote(UUID tenantId, UUID customerId, UUID conversationId, UUID authorId, String body) {
        this.tenantId = tenantId;
        this.customerId = customerId;
        this.conversationId = conversationId;
        this.authorId = authorId;
        this.body = body;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public UUID getConversationId() {
        return conversationId;
    }

    public UUID getAuthorId() {
        return authorId;
    }

    public String getBody() {
        return body;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
