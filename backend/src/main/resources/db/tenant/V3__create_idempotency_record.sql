-- Remembers the result of an operation so a repeated request never runs it twice.
CREATE TABLE idempotency_record (
    person_id       uuid        NOT NULL,
    idempotency_key text        NOT NULL CHECK (idempotency_key ~ '^[A-Za-z0-9_-]{16,128}$'),
    request_hash    bytea       NOT NULL CHECK (octet_length(request_hash) = 32),
    response        jsonb       NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (person_id, idempotency_key)
);

CREATE INDEX idempotency_record_created_at_idx ON idempotency_record (created_at);
