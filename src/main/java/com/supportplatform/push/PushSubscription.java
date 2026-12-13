package com.supportplatform.push;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * One device that gets a person's notifications. Written through
 * {@link PushSubscriptionRepository}'s own statements, so it is read-only here.
 * The endpoint and keys let anyone holding our signing key reach the device:
 * never log them or return them from the API.
 */
@Entity
@Table(name = "push_subscription")
public class PushSubscription {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false, length = 1000)
    private String endpoint;

    @Column(nullable = false, length = 100)
    private String p256dh;

    @Column(nullable = false, length = 50)
    private String auth;

    @Column(name = "user_agent", length = 300)
    private String userAgent;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "disabled_at")
    private Instant disabledAt;

    protected PushSubscription() {
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getUserId() { return userId; }
    String getEndpoint() { return endpoint; }
    String getP256dh() { return p256dh; }
    String getAuth() { return auth; }
    public String getUserAgent() { return userAgent; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getLastUsedAt() { return lastUsedAt; }
    public Instant getDisabledAt() { return disabledAt; }
}
