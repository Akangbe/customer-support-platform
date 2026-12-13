package com.supportplatform.bot;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;

import java.time.Instant;
import java.util.UUID;

/** The bot's memory of one conversation: its step, the answers so far (JSON), and the order it made. */
@Entity
@Table(name = "bot_session")
public class BotSession {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "conversation_id", nullable = false, unique = true)
    private UUID conversationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private BotStep step;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String data;

    @Column(nullable = false)
    private int misses;

    @Column(name = "handed_off", nullable = false)
    private boolean handedOff;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "sim_cursor")
    private Instant simCursor;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BotSession() {
    }

    public BotSession(UUID tenantId, UUID conversationId) {
        this.tenantId = tenantId;
        this.conversationId = conversationId;
        this.step = BotStep.START;
        this.data = "{}";
        this.updatedAt = Instant.now();
    }

    void moveTo(BotStep step, String data) {
        this.step = step;
        this.data = data;
        this.misses = 0;
        this.updatedAt = Instant.now();
    }

    /** @return the misses so far at this step, this one included */
    int miss() {
        this.misses++;
        this.updatedAt = Instant.now();
        return misses;
    }

    void handOff() {
        this.step = BotStep.HANDED_OFF;
        this.handedOff = true;
        this.updatedAt = Instant.now();
    }

    void linkOrder(UUID orderId) {
        this.orderId = orderId;
    }

    void restart() {
        moveTo(BotStep.START, "{}");
        this.orderId = null;
    }

    void advanceSimCursor(Instant to) {
        this.simCursor = to;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getConversationId() { return conversationId; }
    public BotStep getStep() { return step; }
    public String getData() { return data; }
    public int getMisses() { return misses; }
    public boolean isHandedOff() { return handedOff; }
    public Instant getUpdatedAt() { return updatedAt; }
    public UUID getOrderId() { return orderId; }
    public Instant getSimCursor() { return simCursor; }
}
