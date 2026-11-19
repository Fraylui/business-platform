-- How each business calculates commissions. It works from day one with these values.
CREATE TABLE commission_setting (
    singleton        boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    base             text    NOT NULL DEFAULT 'CHARGED' CHECK (base IN ('CHARGED', 'LIST')),
    product_goes_to  text    NOT NULL DEFAULT 'ATTENDANT' CHECK (product_goes_to IN ('ATTENDANT', 'SELLER')),
    record_payments  boolean NOT NULL DEFAULT true,
    period           text    NOT NULL DEFAULT 'WEEK' CHECK (period IN ('DAY', 'WEEK', 'FORTNIGHT', 'MONTH'))
);

INSERT INTO commission_setting DEFAULT VALUES;

-- Rules are never edited: the newest one for a product, and optionally a person, is the one in force. NONE removes it.
CREATE TABLE commission_rule (
    id             uuid        PRIMARY KEY DEFAULT uuidv7(),
    product_id     uuid        NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    person_id      uuid,
    kind           text        NOT NULL CHECK (kind IN ('PERCENT', 'FIXED', 'NONE')),
    basis_points   integer     CHECK (basis_points BETWEEN 1 AND 10000),
    amount_cents   bigint      CHECK (amount_cents > 0),
    set_by         uuid        NOT NULL,
    set_at         timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT commission_rule_value_matches CHECK (
        (kind = 'PERCENT' AND basis_points IS NOT NULL AND amount_cents IS NULL)
        OR (kind = 'FIXED' AND amount_cents IS NOT NULL AND basis_points IS NULL)
        OR (kind = 'NONE' AND basis_points IS NULL AND amount_cents IS NULL))
);

CREATE INDEX commission_rule_product_idx ON commission_rule (product_id, person_id, set_at DESC);

-- What each person earned for each sale line, calculated when it was sold. A return adds a negative entry.
CREATE TABLE commission_entry (
    id             uuid        PRIMARY KEY DEFAULT uuidv7(),
    sale_line_id   uuid        NOT NULL REFERENCES sale_line (id) ON DELETE RESTRICT,
    sale_return_id uuid        REFERENCES sale_return (id) ON DELETE RESTRICT,
    person_id      uuid        NOT NULL,
    branch_id      uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    base_cents     bigint      NOT NULL CHECK (base_cents >= 0),
    kind           text        NOT NULL CHECK (kind IN ('PERCENT', 'FIXED')),
    basis_points   integer,
    amount_cents   bigint      NOT NULL,
    recorded_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT commission_entry_sign CHECK ((sale_return_id IS NULL AND amount_cents >= 0) OR (sale_return_id IS NOT NULL AND amount_cents <= 0))
);

CREATE UNIQUE INDEX commission_entry_once_per_line ON commission_entry (sale_line_id) WHERE sale_return_id IS NULL;
CREATE INDEX commission_entry_person_idx ON commission_entry (person_id, recorded_at DESC);

CREATE TABLE commission_payment (
    id           uuid        PRIMARY KEY,
    person_id    uuid        NOT NULL,
    branch_id    uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    method       text        NOT NULL CHECK (method IN ('CASH', 'YAPE', 'PLIN', 'TRANSFER', 'CARD')),
    amount_cents bigint      NOT NULL CHECK (amount_cents > 0),
    note         text        CHECK (note IS NULL OR (btrim(note) <> '' AND length(note) <= 200)),
    paid_by      uuid        NOT NULL,
    paid_at      timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX commission_payment_person_idx ON commission_payment (person_id, paid_at DESC);

CREATE TRIGGER commission_rule_no_row_change BEFORE UPDATE OR DELETE ON commission_rule
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER commission_rule_no_truncate BEFORE TRUNCATE ON commission_rule
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER commission_entry_no_row_change BEFORE UPDATE OR DELETE ON commission_entry
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER commission_entry_no_truncate BEFORE TRUNCATE ON commission_entry
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER commission_payment_no_row_change BEFORE UPDATE OR DELETE ON commission_payment
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER commission_payment_no_truncate BEFORE TRUNCATE ON commission_payment
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();

-- Commissions paid in cash leave the register.
ALTER TABLE cash_movement
    ADD COLUMN commission_payment_id uuid REFERENCES commission_payment (id) ON DELETE RESTRICT;

ALTER TABLE cash_movement
    DROP CONSTRAINT cash_movement_type_check,
    DROP CONSTRAINT cash_movement_manual_rules;

ALTER TABLE cash_movement
    ADD CONSTRAINT cash_movement_type_check CHECK (type IN (
        'SALE', 'COLLECTION', 'REFUND', 'LAYAWAY_PAYMENT', 'LAYAWAY_REFUND', 'SUPPLIER_PAYMENT', 'COMMISSION_PAYMENT', 'CASH_IN', 'CASH_OUT', 'FLOAT', 'EXPENSE')),
    ADD CONSTRAINT cash_movement_commission_matches CHECK ((type = 'COMMISSION_PAYMENT') = (commission_payment_id IS NOT NULL)),
    ADD CONSTRAINT cash_movement_manual_rules CHECK (
        type IN ('SALE', 'COLLECTION', 'REFUND', 'LAYAWAY_PAYMENT', 'LAYAWAY_REFUND')
        OR (method = 'CASH' AND amount_cents > 0 AND (
            (type IN ('CASH_IN', 'CASH_OUT') AND session_id IS NOT NULL AND note IS NOT NULL)
            OR (type = 'EXPENSE' AND session_id IS NULL AND note IS NOT NULL)
            OR (type = 'FLOAT' AND session_id IS NULL)
            OR type IN ('SUPPLIER_PAYMENT', 'COMMISSION_PAYMENT')
        ))
    );

-- Businesses created before this version get the new permissions in their starting roles.
INSERT INTO role_permission (role_id, permission, scope)
SELECT r.id, p.permission, p.scope
FROM role r
JOIN (VALUES ('OWNER', 'COMMISSION_VIEW', 'ALL'), ('OWNER', 'COMMISSION_MANAGE', 'ALL'),
             ('ADMINISTRATOR', 'COMMISSION_VIEW', 'ALL'), ('ADMINISTRATOR', 'COMMISSION_MANAGE', 'ALL'),
             ('MANAGER', 'COMMISSION_VIEW', 'BRANCH'), ('ACCOUNTANT', 'COMMISSION_VIEW', 'ALL')) AS p (template, permission, scope)
  ON r.template_code = p.template
ON CONFLICT DO NOTHING;
