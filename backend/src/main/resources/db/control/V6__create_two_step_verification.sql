-- The secret stays encrypted; it is only needed while a code is being checked.
CREATE TABLE two_step_secret (
    person_id        uuid        PRIMARY KEY REFERENCES person (id) ON DELETE CASCADE,
    encrypted_secret bytea       NOT NULL,
    confirmed_at     timestamptz,
    last_used_step   bigint      CHECK (last_used_step >= 0),
    failed_attempts  integer     NOT NULL DEFAULT 0 CHECK (failed_attempts >= 0),
    locked_until     timestamptz,
    created_at       timestamptz NOT NULL DEFAULT now()
);

-- Only hashes are stored, so a database leak exposes no usable recovery code.
CREATE TABLE two_step_recovery_code (
    code_hash bytea       PRIMARY KEY CHECK (octet_length(code_hash) = 32),
    person_id uuid        NOT NULL REFERENCES person (id) ON DELETE CASCADE,
    used_at   timestamptz
);

CREATE INDEX two_step_recovery_code_person_idx ON two_step_recovery_code (person_id) WHERE used_at IS NULL;

-- Proves the password was correct while the person enters the second step.
CREATE TABLE two_step_challenge (
    person_id  uuid        PRIMARY KEY REFERENCES person (id) ON DELETE CASCADE,
    token_hash bytea       NOT NULL UNIQUE CHECK (octet_length(token_hash) = 32),
    expires_at timestamptz NOT NULL
);
