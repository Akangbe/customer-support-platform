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

/**
 * An order the bot took (docs/ritarock-bot.md). Named CustomerOrder because
 * "order" is SQL's ORDER BY keyword; the table is {@code orders}.
 *
 * <p>Status moves AWAITING_PAYMENT → PAYMENT_TO_CHECK (a screenshot came in)
 * → PAID (staff confirmed) → IN_PROGRESS → SUBMITTED → DONE, with a rejected
 * payment going back to AWAITING_PAYMENT and CANCELLED reachable from any
 * open status. The transitions live here so no caller can skip one.
 */
@Entity
@Table(name = "orders")
public class CustomerOrder {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 20)
    private String ref;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ServiceCode service;

    @Column(length = 60)
    private String option;

    @Column(name = "is_medical", nullable = false)
    private boolean medical;

    @Column(name = "price_kobo", nullable = false)
    private long priceKobo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "form_status", length = 20)
    private FormStatus formStatus;

    @Column(name = "assigned_user_id")
    private UUID assignedUserId;

    @Column(name = "cancel_reason", columnDefinition = "TEXT")
    private String cancelReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CustomerOrder() {
    }

    public CustomerOrder(UUID tenantId, String ref, UUID customerId, UUID conversationId, ServiceCode service,
                         String option, boolean medical, long priceKobo, FormStatus formStatus) {
        this.tenantId = tenantId;
        this.ref = ref;
        this.customerId = customerId;
        this.conversationId = conversationId;
        this.service = service;
        this.option = option;
        this.medical = medical;
        this.priceKobo = priceKobo;
        this.formStatus = formStatus;
        this.status = OrderStatus.AWAITING_PAYMENT;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    /** A screenshot arrived. Also valid while already PAYMENT_TO_CHECK: a customer may send a clearer one. */
    public void paymentReceived() {
        if (status != OrderStatus.AWAITING_PAYMENT && status != OrderStatus.PAYMENT_TO_CHECK) {
            throw new InvalidOrderStateException("This order is not waiting for a payment");
        }
        move(OrderStatus.PAYMENT_TO_CHECK);
    }

    public void paymentConfirmed() {
        requireStatus(OrderStatus.PAYMENT_TO_CHECK, "There is no payment waiting to be checked");
        move(OrderStatus.PAID);
    }

    public void paymentRejected() {
        requireStatus(OrderStatus.PAYMENT_TO_CHECK, "There is no payment waiting to be checked");
        move(OrderStatus.AWAITING_PAYMENT);
    }

    public void advanceTo(OrderStatus next) {
        if (status.manualNext().filter(next::equals).isEmpty()) {
            throw new InvalidOrderStateException("An order cannot move from " + status + " to " + next);
        }
        move(next);
    }

    public void cancel(String reason) {
        if (status.isClosed()) {
            throw new InvalidOrderStateException("This order is already closed");
        }
        this.cancelReason = reason;
        move(OrderStatus.CANCELLED);
    }

    public void assignTo(UUID userId) {
        this.assignedUserId = userId;
        this.updatedAt = Instant.now();
    }

    public void formSubmitted() {
        this.formStatus = FormStatus.SUBMITTED;
        this.updatedAt = Instant.now();
    }

    /** A fresh link went out for a form that is still to be filled. */
    public void formSentAgain() {
        if (formStatus == FormStatus.EXPIRED) {
            this.formStatus = FormStatus.SENT;
        }
    }

    /** The customer still has to fill the form before paying. */
    public boolean isFormPending() {
        return formStatus == FormStatus.SENT || formStatus == FormStatus.EXPIRED;
    }

    public void formExpired() {
        if (formStatus == FormStatus.SENT) {
            this.formStatus = FormStatus.EXPIRED;
        }
    }

    private void requireStatus(OrderStatus expected, String message) {
        if (status != expected) {
            throw new InvalidOrderStateException(message);
        }
    }

    private void move(OrderStatus next) {
        this.status = next;
        this.updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public String getRef() { return ref; }
    public UUID getCustomerId() { return customerId; }
    public UUID getConversationId() { return conversationId; }
    public ServiceCode getService() { return service; }
    public String getOption() { return option; }
    public boolean isMedical() { return medical; }
    public long getPriceKobo() { return priceKobo; }
    public OrderStatus getStatus() { return status; }
    public FormStatus getFormStatus() { return formStatus; }
    public UUID getAssignedUserId() { return assignedUserId; }
    public String getCancelReason() { return cancelReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
