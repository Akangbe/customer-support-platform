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

/** A payment screenshot the customer sent, and the staff decision on it. */
@Entity
@Table(name = "order_payment")
public class OrderPayment {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "attachment_id", nullable = false)
    private UUID attachmentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "reject_reason", columnDefinition = "TEXT")
    private String rejectReason;

    protected OrderPayment() {
    }

    public OrderPayment(UUID tenantId, UUID orderId, UUID attachmentId) {
        this.tenantId = tenantId;
        this.orderId = orderId;
        this.attachmentId = attachmentId;
        this.status = PaymentStatus.PENDING_REVIEW;
        this.submittedAt = Instant.now();
    }

    public void confirm(UUID reviewer) {
        review(PaymentStatus.CONFIRMED, reviewer, null);
    }

    public void reject(UUID reviewer, String reason) {
        review(PaymentStatus.REJECTED, reviewer, reason);
    }

    /** A newer screenshot arrived before anyone looked at this one. */
    public void supersede() {
        if (status == PaymentStatus.PENDING_REVIEW) {
            this.status = PaymentStatus.REJECTED;
            this.rejectReason = "Replaced by a newer screenshot";
            this.reviewedAt = Instant.now();
        }
    }

    private void review(PaymentStatus outcome, UUID reviewer, String reason) {
        if (status != PaymentStatus.PENDING_REVIEW) {
            throw new InvalidOrderStateException("This payment has already been reviewed");
        }
        this.status = outcome;
        this.reviewedBy = reviewer;
        this.reviewedAt = Instant.now();
        this.rejectReason = reason;
    }

    public UUID getId() { return id; }
    public UUID getOrderId() { return orderId; }
    public UUID getAttachmentId() { return attachmentId; }
    public PaymentStatus getStatus() { return status; }
    public Instant getSubmittedAt() { return submittedAt; }
    public UUID getReviewedBy() { return reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
    public String getRejectReason() { return rejectReason; }
}
