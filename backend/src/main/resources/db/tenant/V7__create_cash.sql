-- Each branch decides how it controls its money. Changing the mode never touches the history.
CREATE TABLE branch_cash_setting (
    branch_id uuid PRIMARY KEY REFERENCES branch (id) ON DELETE RESTRICT,
    mode      text NOT NULL DEFAULT 'INCOME_ONLY' CHECK (mode IN ('INCOME_ONLY', 'SHARED', 'PER_USER', 'MULTIPLE'))
);

CREATE TABLE cash_register (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    branch_id  uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    name       text        NOT NULL CHECK (btrim(name) <> ''),
    is_default boolean     NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX cash_register_name_idx ON cash_register (branch_id, lower(name));
CREATE UNIQUE INDEX cash_register_default_idx ON cash_register (branch_id) WHERE is_default;

CREATE FUNCTION create_branch_cash() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    INSERT INTO branch_cash_setting (branch_id) VALUES (NEW.id);
    INSERT INTO cash_register (branch_id, name, is_default) VALUES (NEW.id, 'Caja principal', true);
    RETURN NEW;
END;
$$;

CREATE TRIGGER branch_default_cash
    AFTER INSERT ON branch
    FOR EACH ROW EXECUTE FUNCTION create_branch_cash();

INSERT INTO branch_cash_setting (branch_id) SELECT id FROM branch;
INSERT INTO cash_register (branch_id, name, is_default) SELECT id, 'Caja principal', true FROM branch;

-- One person responsible for one register, from opening until the money is counted.
CREATE TABLE cash_session (
    id               uuid        PRIMARY KEY DEFAULT uuidv7(),
    register_id      uuid        NOT NULL REFERENCES cash_register (id) ON DELETE RESTRICT,
    branch_id        uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    mode             text        NOT NULL CHECK (mode IN ('SHARED', 'PER_USER', 'MULTIPLE')),
    status           text        NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED')),
    opened_by        uuid        NOT NULL,
    opened_at        timestamptz NOT NULL DEFAULT now(),
    opening_cents    bigint      NOT NULL CHECK (opening_cents >= 0),
    closed_by        uuid,
    closed_at        timestamptz,
    expected_cents   bigint      CHECK (expected_cents >= 0),
    counted_cents    bigint      CHECK (counted_cents >= 0),
    difference_cents bigint,
    closing_note     text        CHECK (closing_note IS NULL OR btrim(closing_note) <> ''),
    CONSTRAINT cash_session_close_complete CHECK (
        (status = 'OPEN' AND closed_by IS NULL AND closed_at IS NULL AND expected_cents IS NULL AND counted_cents IS NULL AND difference_cents IS NULL)
        OR (status = 'CLOSED' AND closed_by IS NOT NULL AND closed_at IS NOT NULL AND expected_cents IS NOT NULL AND counted_cents IS NOT NULL
            AND difference_cents = counted_cents - expected_cents)
    ),
    CONSTRAINT cash_session_difference_explained CHECK (difference_cents IS NULL OR difference_cents = 0 OR closing_note IS NOT NULL)
);

CREATE UNIQUE INDEX cash_session_one_per_register_idx ON cash_session (register_id) WHERE status = 'OPEN' AND mode <> 'PER_USER';
CREATE UNIQUE INDEX cash_session_one_per_person_idx ON cash_session (branch_id, opened_by) WHERE status = 'OPEN';
CREATE INDEX cash_session_register_idx ON cash_session (register_id, opened_at DESC);

CREATE FUNCTION protect_cash_session() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF TG_OP = 'DELETE' OR OLD.status = 'CLOSED' THEN
        RAISE EXCEPTION 'closed cash sessions are append-only' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER cash_session_protected
    BEFORE UPDATE OR DELETE ON cash_session
    FOR EACH ROW EXECUTE FUNCTION protect_cash_session();
CREATE TRIGGER cash_session_no_truncate
    BEFORE TRUNCATE ON cash_session
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();

-- Every sol that comes in or goes out, in every mode, even without a register session.
CREATE TABLE cash_movement (
    id           uuid        PRIMARY KEY DEFAULT uuidv7(),
    branch_id    uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    session_id   uuid        REFERENCES cash_session (id) ON DELETE RESTRICT,
    business_day date        NOT NULL,
    type         text        NOT NULL CHECK (type IN ('SALE', 'CASH_IN', 'CASH_OUT', 'FLOAT', 'EXPENSE')),
    method       text        NOT NULL CHECK (method IN ('CASH', 'YAPE', 'PLIN', 'TRANSFER', 'CARD')),
    amount_cents bigint      NOT NULL CHECK (amount_cents >= 0),
    sale_id      uuid        REFERENCES sale (id) ON DELETE RESTRICT,
    note         text        CHECK (note IS NULL OR btrim(note) <> ''),
    actor_id     uuid        NOT NULL,
    occurred_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT cash_movement_sale_matches CHECK ((type = 'SALE') = (sale_id IS NOT NULL)),
    CONSTRAINT cash_movement_manual_rules CHECK (
        type = 'SALE'
        OR (method = 'CASH' AND amount_cents > 0 AND (
            (type IN ('CASH_IN', 'CASH_OUT') AND session_id IS NOT NULL AND note IS NOT NULL)
            OR (type = 'EXPENSE' AND session_id IS NULL AND note IS NOT NULL)
            OR (type = 'FLOAT' AND session_id IS NULL)
        ))
    )
);

CREATE UNIQUE INDEX cash_movement_sale_idx ON cash_movement (sale_id) WHERE sale_id IS NOT NULL;
CREATE INDEX cash_movement_session_idx ON cash_movement (session_id, id);
CREATE INDEX cash_movement_branch_day_idx ON cash_movement (branch_id, business_day, type);

CREATE TRIGGER cash_movement_no_row_change BEFORE UPDATE OR DELETE ON cash_movement
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER cash_movement_no_truncate BEFORE TRUNCATE ON cash_movement
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();

-- A quick check of the drawer for branches that do not open a register.
CREATE TABLE cash_count (
    id               uuid        PRIMARY KEY DEFAULT uuidv7(),
    branch_id        uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    business_day     date        NOT NULL,
    expected_cents   bigint      NOT NULL,
    counted_cents    bigint      NOT NULL CHECK (counted_cents >= 0),
    difference_cents bigint      NOT NULL,
    note             text        CHECK (note IS NULL OR btrim(note) <> ''),
    counted_by       uuid        NOT NULL,
    counted_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT cash_count_difference_adds_up CHECK (difference_cents = counted_cents - expected_cents)
);

CREATE INDEX cash_count_branch_day_idx ON cash_count (branch_id, business_day, id DESC);

CREATE TRIGGER cash_count_no_row_change BEFORE UPDATE OR DELETE ON cash_count
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER cash_count_no_truncate BEFORE TRUNCATE ON cash_count
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
