-- One identity per person, shared across every business they work with.
CREATE TABLE person (
    id               uuid        PRIMARY KEY DEFAULT uuidv7(),
    first_names      text        NOT NULL CHECK (btrim(first_names) <> ''),
    paternal_surname text        NOT NULL CHECK (btrim(paternal_surname) <> ''),
    maternal_surname text        NOT NULL CHECK (btrim(maternal_surname) <> ''),
    phone            text        NOT NULL UNIQUE CHECK (phone ~ '^9[0-9]{8}$'),
    status           text        NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'disabled')),
    created_at       timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE person_credential (
    person_id            uuid        PRIMARY KEY REFERENCES person (id) ON DELETE CASCADE,
    password_hash        text        NOT NULL CHECK (password_hash LIKE '$argon2id$%'),
    must_change_password boolean     NOT NULL DEFAULT false,
    failed_attempts      integer     NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
    locked_until         timestamptz,
    updated_at           timestamptz NOT NULL DEFAULT now()
);

-- Only a hash of the session token is stored, so a database leak exposes no usable session.
CREATE TABLE auth_session (
    id                  uuid        PRIMARY KEY DEFAULT uuidv7(),
    token_hash          bytea       NOT NULL UNIQUE CHECK (octet_length(token_hash) = 32),
    person_id           uuid        NOT NULL REFERENCES person (id) ON DELETE CASCADE,
    created_at          timestamptz NOT NULL DEFAULT now(),
    last_seen_at        timestamptz NOT NULL DEFAULT now(),
    idle_expires_at     timestamptz NOT NULL,
    absolute_expires_at timestamptz NOT NULL,
    revoked_at          timestamptz,
    CONSTRAINT auth_session_valid_window CHECK (idle_expires_at <= absolute_expires_at)
);

CREATE INDEX auth_session_person_idx ON auth_session (person_id) WHERE revoked_at IS NULL;
