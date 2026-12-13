-- Staff push notifications (docs/push-notifications.md). Two new tables; no
-- existing table or row changes.

-- One browser or installed app that agreed to notifications. The browser
-- gives out the endpoint, so it is unique across tenants: when another person
-- signs in on the same device, the row moves to them.
CREATE TABLE push_subscription (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id    UUID NOT NULL REFERENCES tenant (id),
    user_id      UUID NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    endpoint     VARCHAR(1000) NOT NULL UNIQUE,
    p256dh       VARCHAR(100) NOT NULL,
    auth         VARCHAR(50) NOT NULL,
    user_agent   VARCHAR(300),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_used_at TIMESTAMPTZ,
    -- Set when the push service says the subscription no longer exists.
    disabled_at  TIMESTAMPTZ
);

CREATE INDEX idx_push_subscription_tenant_user ON push_subscription (tenant_id, user_id);

-- What a person wants to hear about. No row means everything is on.
CREATE TABLE push_preference (
    user_id             UUID PRIMARY KEY REFERENCES app_user (id) ON DELETE CASCADE,
    tenant_id           UUID NOT NULL REFERENCES tenant (id),
    assigned_messages   BOOLEAN NOT NULL DEFAULT TRUE,
    unassigned_messages BOOLEAN NOT NULL DEFAULT TRUE,
    chat_assigned       BOOLEAN NOT NULL DEFAULT TRUE,
    bot_handoff         BOOLEAN NOT NULL DEFAULT TRUE,
    payment_received    BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
