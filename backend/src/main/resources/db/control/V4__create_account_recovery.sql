-- The recovery address only counts once its owner has confirmed it from the inbox.
ALTER TABLE person
    ADD COLUMN verified_email    text CHECK (verified_email ~ '^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$'),
    ADD COLUMN email_verified_at timestamptz,
    ADD CONSTRAINT person_email_verification_date CHECK ((verified_email IS NULL) = (email_verified_at IS NULL));

-- Single-use links sent by email. Only a hash is stored, so a database leak exposes no usable link.
CREATE TABLE account_token (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    token_hash bytea       NOT NULL UNIQUE CHECK (octet_length(token_hash) = 32),
    person_id  uuid        NOT NULL REFERENCES person (id) ON DELETE CASCADE,
    purpose    text        NOT NULL CHECK (purpose IN ('password_reset', 'email_verification')),
    email      text,
    created_at timestamptz NOT NULL DEFAULT now(),
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    CONSTRAINT account_token_valid_window CHECK (expires_at > created_at),
    CONSTRAINT account_token_email_target CHECK ((purpose = 'email_verification') = (email IS NOT NULL))
);

CREATE INDEX account_token_person_idx ON account_token (person_id, purpose, created_at DESC);
