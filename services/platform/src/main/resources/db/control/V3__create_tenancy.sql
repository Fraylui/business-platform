-- Each business gets its own database and credentials; this registry only knows how to reach them.
CREATE TABLE tenant (
    id                 uuid        PRIMARY KEY DEFAULT uuidv7(),
    trade_name         text        NOT NULL CHECK (btrim(trade_name) <> ''),
    district_code      text        NOT NULL CHECK (district_code ~ '^[0-9]{6}$'),
    status             text        NOT NULL DEFAULT 'provisioning'
                                   CHECK (status IN ('provisioning', 'active', 'suspended', 'failed')),
    database_name      text        NOT NULL UNIQUE CHECK (database_name ~ '^tenant_[0-9a-f]{32}$'),
    database_role      text        NOT NULL UNIQUE CHECK (database_role ~ '^tenant_[0-9a-f]{32}_app$'),
    encrypted_password bytea       NOT NULL,
    created_at         timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE tenant_activity (
    tenant_id uuid NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    activity  text NOT NULL CHECK (btrim(activity) <> ''),
    PRIMARY KEY (tenant_id, activity)
);

CREATE TABLE membership (
    person_id  uuid        NOT NULL REFERENCES person (id) ON DELETE RESTRICT,
    tenant_id  uuid        NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    status     text        NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'revoked')),
    created_at timestamptz NOT NULL DEFAULT now(),
    revoked_at timestamptz,
    PRIMARY KEY (person_id, tenant_id),
    CONSTRAINT membership_revocation_date CHECK ((status = 'revoked') = (revoked_at IS NOT NULL))
);

CREATE INDEX membership_tenant_idx ON membership (tenant_id);

-- Business database roles must never reach the control database.
DO $$
BEGIN
    EXECUTE format('REVOKE CONNECT ON DATABASE %I FROM PUBLIC', current_database());
END;
$$;
