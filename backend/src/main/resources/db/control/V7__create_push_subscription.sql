-- Each phone or computer where a person allowed notifications. A person may have several; any can be removed.
CREATE TABLE push_subscription (
    id           uuid        PRIMARY KEY DEFAULT uuidv7(),
    person_id    uuid        NOT NULL REFERENCES person (id) ON DELETE CASCADE,
    endpoint     text        NOT NULL UNIQUE CHECK (endpoint ~ '^https?://' AND length(endpoint) <= 1000),
    p256dh       text        NOT NULL CHECK (length(p256dh) BETWEEN 80 AND 100),
    auth         text        NOT NULL CHECK (length(auth) BETWEEN 16 AND 30),
    created_at   timestamptz NOT NULL DEFAULT now(),
    last_sent_at timestamptz
);

CREATE INDEX push_subscription_person_idx ON push_subscription (person_id);
