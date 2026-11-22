-- Keys other systems use to read a business's data. Only the prefix and a hash are kept: the key itself is shown once.
-- They live in the central database because the business must be known before its own database is opened.
CREATE TABLE api_key (
    id           uuid        PRIMARY KEY DEFAULT uuidv7(),
    tenant_id    uuid        NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    name         text        NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 60),
    prefix       text        NOT NULL UNIQUE CHECK (prefix ~ '^[a-z0-9]{8}$'),
    secret_hash  bytea       NOT NULL CHECK (length(secret_hash) = 32),
    scopes       text[]      NOT NULL CHECK (cardinality(scopes) BETWEEN 1 AND 5),
    created_by   uuid        NOT NULL REFERENCES person (id) ON DELETE RESTRICT,
    created_at   timestamptz NOT NULL DEFAULT now(),
    last_used_at timestamptz,
    revoked_at   timestamptz
);

CREATE INDEX api_key_tenant_idx ON api_key (tenant_id);
