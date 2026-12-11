package com.supportplatform.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;

import java.time.Instant;
import java.util.UUID;

/** A document uploaded through the public form; the bytes are an attachment in object storage. */
@Entity
@Table(name = "order_file")
public class OrderFile {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private OrderFileKind kind;

    @Column(name = "attachment_id", nullable = false)
    private UUID attachmentId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected OrderFile() {
    }

    public OrderFile(UUID tenantId, UUID orderId, OrderFileKind kind, UUID attachmentId) {
        this.tenantId = tenantId;
        this.orderId = orderId;
        this.kind = kind;
        replace(attachmentId);
    }

    /** The customer picked a different file for the same document. */
    public void replace(UUID attachmentId) {
        this.attachmentId = attachmentId;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getOrderId() { return orderId; }
    public OrderFileKind getKind() { return kind; }
    public UUID getAttachmentId() { return attachmentId; }
}
