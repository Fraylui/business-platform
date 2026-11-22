-- What happened in the business, written in the same transaction as the change, so an event exists only if the change does.
CREATE TABLE business_event (
    id           uuid        PRIMARY KEY DEFAULT uuidv7(),
    type         text        NOT NULL CHECK (type ~ '^[a-z]+(\.[a-z-]+)+$'),
    occurred_at  timestamptz NOT NULL DEFAULT now(),
    subject_type text        NOT NULL CHECK (btrim(subject_type) <> ''),
    subject_id   uuid        NOT NULL,
    actor_id     uuid,
    branch_id    uuid,
    payload      jsonb       NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(payload) = 'object' AND pg_column_size(payload) <= 8192)
);

CREATE INDEX business_event_occurred_at_idx ON business_event (occurred_at);

-- How far each consumer (rules, webhooks, live screens) has read, so a failing one never holds back the others.
CREATE TABLE event_cursor (
    consumer        text        PRIMARY KEY CHECK (consumer ~ '^[a-z-]+$'),
    last_event_id   uuid,
    failures        integer     NOT NULL DEFAULT 0 CHECK (failures >= 0),
    retry_at        timestamptz,
    paused          boolean     NOT NULL DEFAULT false,
    last_error      text        CHECK (length(last_error) <= 500),
    updated_at      timestamptz NOT NULL DEFAULT now()
);
