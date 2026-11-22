-- Addresses of other systems the business wants to hear about its events.
CREATE TABLE webhook_endpoint (
    id            uuid        PRIMARY KEY DEFAULT uuidv7(),
    url           text        NOT NULL CHECK (url LIKE 'https://%' AND length(url) <= 500),
    secret_sealed bytea       NOT NULL,
    event_types   text[]      NOT NULL CHECK (cardinality(event_types) BETWEEN 1 AND 10),
    enabled       boolean     NOT NULL DEFAULT true,
    created_by    uuid        NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now()
);

-- One delivery per address and event, retried on its own schedule so a dead address never holds back the rest.
CREATE TABLE webhook_delivery (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    endpoint_id     uuid        NOT NULL REFERENCES webhook_endpoint (id) ON DELETE CASCADE,
    event_id        uuid        NOT NULL,
    event_type      text        NOT NULL,
    body            text        NOT NULL CHECK (length(body) <= 16384),
    status          text        NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'GAVE_UP')),
    attempts        integer     NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    response_code   integer,
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    last_attempt_at timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT webhook_delivery_once UNIQUE (endpoint_id, event_id)
);

CREATE INDEX webhook_delivery_due_idx ON webhook_delivery (next_attempt_at) WHERE status IN ('PENDING', 'FAILED');
CREATE INDEX webhook_delivery_recent_idx ON webhook_delivery (created_at DESC);
