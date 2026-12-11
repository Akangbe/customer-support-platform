package com.supportplatform.tenant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.UuidGenerator;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tenant")
@EntityListeners(AuditingEntityListener.class)
public class Tenant {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String slug;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TenantStatus status;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Whether inbound WhatsApp messages reach the ordering bot (docs/ritarock-bot.md). Set by an operator. */
    @Column(name = "bot_enabled", nullable = false)
    private boolean botEnabled;

    /** Printed before order numbers, e.g. "RR" in RR-10042. */
    @Column(name = "order_ref_prefix", nullable = false, length = 6)
    private String orderRefPrefix = "ORD";

    /** When set, the bot starts only on chats that mention it; see V25. Set by an operator. */
    @Column(name = "bot_trigger", length = 40)
    private String botTrigger;

    /** When set, the name the bot and the NERD form use instead of the workspace's. Set by an operator. */
    @Column(name = "bot_display_name", length = 100)
    private String botDisplayName;

    protected Tenant() {
    }

    public Tenant(String name, String slug) {
        this.name = name;
        this.slug = slug;
        this.status = TenantStatus.ACTIVE;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getSlug() {
        return slug;
    }

    public TenantStatus getStatus() {
        return status;
    }

    public boolean isBotEnabled() {
        return botEnabled;
    }

    public String getOrderRefPrefix() {
        return orderRefPrefix;
    }

    public String getBotTrigger() {
        return botTrigger;
    }

    /** The name customers see from the bot: the display name if one is set, else the workspace's. */
    public String botName() {
        return botDisplayName == null || botDisplayName.isBlank() ? name : botDisplayName;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
