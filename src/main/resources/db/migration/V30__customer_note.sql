-- Internal notes staff keep about a customer. Never sent to the customer.
-- A new, empty table; no other table and no row changes.
CREATE TABLE customer_note (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       UUID NOT NULL REFERENCES tenant (id),
    customer_id     UUID NOT NULL REFERENCES customer (id),
    -- The chat it was written from, when it was written from one.
    conversation_id UUID REFERENCES conversation (id),
    author_id       UUID NOT NULL REFERENCES app_user (id),
    body            VARCHAR(4000) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_customer_note_customer ON customer_note (tenant_id, customer_id, created_at DESC);
