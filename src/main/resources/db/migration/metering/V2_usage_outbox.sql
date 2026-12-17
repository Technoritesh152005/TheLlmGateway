-- Transactional OUTBOX for usage events. Every request writes one row here (cheap, in Postgres);
-- a relay publishes the rows to Kafka. If Kafka is down the rows simply wait: nothing is lost.
CREATE TABLE usage_outbox (
    id           BIGSERIAL    PRIMARY KEY,
    event_id     VARCHAR(64)  NOT NULL,          -- the gateway request id (also the billing idempotency key)
    tenant_id    UUID         NOT NULL,
    payload      TEXT         NOT NULL,          -- the encoded usage event (see UsageEvent)
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,                    -- NULL = not yet sent to Kafka
    CONSTRAINT usage_outbox_event_key UNIQUE (event_id)
);

-- The relay only reads unpublished rows, oldest first: a small partial index keeps that fast.
CREATE INDEX usage_outbox_pending_idx ON usage_outbox (id) WHERE published_at IS NULL;
