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

    /** When a person last claimed the chat. Their messages are looked up, not kept here. */
    @Column(name = "person_at")
    private Instant personAt;

    /** When the bot last passed the chat to a person. Kept after the customer calls the bot back. */
    @Column(name = "handed_off_at")
    private Instant handedOffAt;

    /** When the customer last called the bot back after a person had the chat. */
    @Column(name = "resumed_at")
    private Instant resumedAt;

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
        this.handedOffAt = this.updatedAt;
    }

    /** The customer called the bot back. The caller moves it to a step. */
    void resume() {
        this.handedOff = false;
        this.resumedAt = Instant.now();
    }

    void personTookChat() {
        this.personAt = Instant.now();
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
    public Instant getPersonAt() { return personAt; }
    /** Null if never. A hand-off from before the time was kept has only the last update to go by. */
    public Instant getHandedOffAt() { return handedOffAt == null && handedOff ? updatedAt : handedOffAt; }
    public Instant getResumedAt() { return resumedAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public UUID getOrderId() { return orderId; }
    public Instant getSimCursor() { return simCursor; }
}
