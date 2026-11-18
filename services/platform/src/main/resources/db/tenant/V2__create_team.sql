CREATE TABLE branch (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    name       text        NOT NULL UNIQUE CHECK (btrim(name) <> ''),
    is_main    boolean     NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX branch_single_main_idx ON branch (is_main) WHERE is_main;

CREATE TABLE role (
    id            uuid        PRIMARY KEY DEFAULT uuidv7(),
    template_code text        UNIQUE,
    name          text        NOT NULL CHECK (btrim(name) <> ''),
    is_owner      boolean     NOT NULL DEFAULT false,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX role_name_idx ON role (lower(name));
CREATE UNIQUE INDEX role_single_owner_idx ON role (is_owner) WHERE is_owner;

CREATE TABLE role_permission (
    role_id    uuid NOT NULL REFERENCES role (id) ON DELETE CASCADE,
    permission text NOT NULL CHECK (permission ~ '^[A-Z_]+$'),
    scope      text NOT NULL CHECK (scope IN ('ALL', 'BRANCH', 'OWN')),
    PRIMARY KEY (role_id, permission)
);

CREATE TABLE role_limit (
    role_id     uuid   NOT NULL REFERENCES role (id) ON DELETE CASCADE,
    limit_key   text   NOT NULL CHECK (limit_key IN ('DISCOUNT_PERCENT', 'VOID_CENTS', 'CREDIT_CENTS', 'STOCK_ADJUST_UNITS')),
    limit_value bigint NOT NULL CHECK (limit_value >= 0),
    PRIMARY KEY (role_id, limit_key),
    CONSTRAINT role_limit_percent_range CHECK (limit_key <> 'DISCOUNT_PERCENT' OR limit_value <= 100)
);

-- The person lives in the control database; names are kept here for this business's history.
CREATE TABLE staff_member (
    person_id        uuid        PRIMARY KEY,
    first_names      text        NOT NULL CHECK (btrim(first_names) <> ''),
    paternal_surname text        NOT NULL CHECK (btrim(paternal_surname) <> ''),
    maternal_surname text        NOT NULL CHECK (btrim(maternal_surname) <> ''),
    phone            text        NOT NULL CHECK (phone ~ '^9[0-9]{8}$'),
    status           text        NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'revoked')),
    joined_at        timestamptz NOT NULL DEFAULT now(),
    revoked_at       timestamptz,
    CONSTRAINT staff_member_revocation_date CHECK ((status = 'revoked') = (revoked_at IS NOT NULL))
);

-- A missing branch means the assignment applies to every branch.
CREATE TABLE staff_assignment (
    id        uuid PRIMARY KEY DEFAULT uuidv7(),
    person_id uuid NOT NULL REFERENCES staff_member (person_id) ON DELETE CASCADE,
    role_id   uuid NOT NULL REFERENCES role (id) ON DELETE RESTRICT,
    branch_id uuid REFERENCES branch (id) ON DELETE RESTRICT,
    CONSTRAINT staff_assignment_unique UNIQUE NULLS NOT DISTINCT (person_id, role_id, branch_id)
);

CREATE INDEX staff_assignment_role_idx ON staff_assignment (role_id);
CREATE INDEX staff_assignment_branch_idx ON staff_assignment (branch_id);
