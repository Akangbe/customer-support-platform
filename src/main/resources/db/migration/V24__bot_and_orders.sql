-- The WhatsApp ordering bot (docs/ritarock-bot.md): prices, bank details,
-- per-conversation bot state, orders with their answers, files and payment
-- screenshots, and the single-use links to the public NERD form.

-- Off by default: a tenant's inbound messages only reach the bot once an
-- operator turns it on (see scripts/seed-ritarock-bot.sql).
ALTER TABLE tenant ADD COLUMN bot_enabled BOOLEAN NOT NULL DEFAULT FALSE;
-- Printed before the order number the customer is given, e.g. RR-10042.
ALTER TABLE tenant ADD COLUMN order_ref_prefix VARCHAR(6) NOT NULL DEFAULT 'ORD';

CREATE TABLE service_price (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL REFERENCES tenant (id),
    service     VARCHAR(40) NOT NULL CHECK (service IN (
                    'DIRECT_POSTING', 'INCAMP_REDEPLOYMENT', 'OUTCAMP_REDEPLOYMENT', 'INCAMP_PPA_POSTING',
                    'RELOCATION', 'MEDICAL_FITNESS', 'NERD_REGISTRATION')),
    -- 'Lagos or Abuja', 'Other states', a PPA state, or NULL when one price covers every place.
    option      VARCHAR(60),
    is_medical  BOOLEAN NOT NULL DEFAULT FALSE,
    price_kobo  BIGINT NOT NULL CHECK (price_kobo > 0),
    active      BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order  INT NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_service_price_choice
    ON service_price (tenant_id, service, lower(coalesce(option, '')), is_medical);

CREATE TABLE tenant_payment_details (
    tenant_id       UUID PRIMARY KEY REFERENCES tenant (id),
    account_name    VARCHAR(100) NOT NULL,
    account_number  VARCHAR(10) NOT NULL CHECK (account_number ~ '^[0-9]{10}$'),
    bank_name       VARCHAR(100) NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE SEQUENCE order_ref_seq START WITH 10001;

CREATE TABLE orders (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id         UUID NOT NULL REFERENCES tenant (id),
    ref               VARCHAR(20) NOT NULL,
    customer_id       UUID NOT NULL REFERENCES customer (id),
    conversation_id   UUID NOT NULL REFERENCES conversation (id),
    service           VARCHAR(40) NOT NULL,
    option            VARCHAR(60),
    is_medical        BOOLEAN NOT NULL DEFAULT FALSE,
    price_kobo        BIGINT NOT NULL CHECK (price_kobo > 0),
    status            VARCHAR(20) NOT NULL CHECK (status IN (
                          'AWAITING_PAYMENT', 'PAYMENT_TO_CHECK', 'PAID', 'IN_PROGRESS', 'SUBMITTED', 'DONE', 'CANCELLED')),
    -- NOT_SENT/SENT/SUBMITTED/EXPIRED for services with a web form; NULL otherwise.
    form_status       VARCHAR(20) CHECK (form_status IN ('NOT_SENT', 'SENT', 'SUBMITTED', 'EXPIRED')),
    assigned_user_id  UUID REFERENCES app_user (id),
    cancel_reason     TEXT,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_orders_tenant_ref UNIQUE (tenant_id, ref)
);
CREATE INDEX idx_orders_tenant_status_created ON orders (tenant_id, status, created_at DESC);
CREATE INDEX idx_orders_tenant_created ON orders (tenant_id, created_at DESC);
CREATE INDEX idx_orders_conversation ON orders (conversation_id);

-- One answer per row. Values are encrypted (AES-GCM, the same key as the
-- WhatsApp credentials): they include NINs, dates of birth and addresses.
CREATE TABLE order_field (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID NOT NULL REFERENCES tenant (id),
    order_id         UUID NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    field_key        VARCHAR(60) NOT NULL,
    label            VARCHAR(100) NOT NULL,
    section          VARCHAR(60) NOT NULL,
    value_encrypted  TEXT NOT NULL,
    sort_order       INT NOT NULL DEFAULT 0,
    CONSTRAINT uq_order_field_key UNIQUE (order_id, field_key)
);

-- A document uploaded through the public form. The bytes live in object
-- storage behind an attachment row, like every other file.
CREATE TABLE order_file (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id      UUID NOT NULL REFERENCES tenant (id),
    order_id       UUID NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    kind           VARCHAR(40) NOT NULL CHECK (kind IN (
                       'PASSPORT_PHOTO', 'NIN_PICTURE', 'CERTIFICATION_PAGE', 'PROJECT_PDF', 'CERTIFICATE_OR_RESULT')),
    attachment_id  UUID NOT NULL REFERENCES attachment (id),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_order_file_kind UNIQUE (order_id, kind)
);

-- A payment screenshot the customer sent on WhatsApp, and what staff decided.
CREATE TABLE order_payment (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID NOT NULL REFERENCES tenant (id),
    order_id        UUID NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    attachment_id   UUID NOT NULL REFERENCES attachment (id),
    status          VARCHAR(20) NOT NULL CHECK (status IN ('PENDING_REVIEW', 'CONFIRMED', 'REJECTED')),
    submitted_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    reviewed_by     UUID REFERENCES app_user (id),
    reviewed_at     TIMESTAMPTZ,
    reject_reason   TEXT
);
CREATE INDEX idx_order_payment_order ON order_payment (order_id, submitted_at DESC);

-- Single-use, 7-day links to the public form. Only the SHA-256 of the token
-- is stored, as with password reset links.
CREATE TABLE form_token (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id   UUID NOT NULL REFERENCES tenant (id),
    order_id    UUID NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL UNIQUE,
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_form_token_order ON form_token (order_id);

-- Where the bot is in its conversation with one customer. Deleted when the
-- conversation is closed, so the next chat starts from the menu.
CREATE TABLE bot_session (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID NOT NULL REFERENCES tenant (id),
    conversation_id  UUID NOT NULL UNIQUE REFERENCES conversation (id),
    step             VARCHAR(40) NOT NULL,
    -- JSON object of the answers gathered so far.
    data             TEXT NOT NULL DEFAULT '{}',
    misses           INT NOT NULL DEFAULT 0,
    handed_off       BOOLEAN NOT NULL DEFAULT FALSE,
    order_id         UUID REFERENCES orders (id),
    -- Simulator only: the newest outbound message already shown.
    sim_cursor       TIMESTAMPTZ,
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Reply buttons or a list sent with a message (JSON), and the id of the
-- button or row a customer tapped.
ALTER TABLE message ADD COLUMN interactive TEXT;
ALTER TABLE message ADD COLUMN reply_id VARCHAR(200);

ALTER TABLE audit_log DROP CONSTRAINT audit_log_action_check;
ALTER TABLE audit_log ADD CONSTRAINT audit_log_action_check CHECK (action IN (
    'USER_INVITED', 'USER_ROLE_CHANGED', 'USER_DISABLED', 'USER_ENABLED',
    'CONVERSATION_ASSIGNED', 'CONVERSATION_UNASSIGNED', 'WHATSAPP_CONNECTED',
    'API_KEY_CREATED', 'API_KEY_UPDATED', 'API_KEY_DEACTIVATED', 'API_KEY_REACTIVATED',
    'CLIENT_RECIPIENT_VIEWED',
    'PASSWORD_RESET_REQUESTED', 'PASSWORD_RESET_COMPLETED',
    'ORDER_PAYMENT_CONFIRMED', 'ORDER_PAYMENT_REJECTED', 'ORDER_ASSIGNED', 'ORDER_STATUS_CHANGED',
    'ORDER_CANCELLED', 'PRICE_CHANGED', 'PAYMENT_DETAILS_CHANGED'
));
