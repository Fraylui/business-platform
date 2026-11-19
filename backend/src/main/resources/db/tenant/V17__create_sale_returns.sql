-- Return numbers have no gaps, like sale numbers.
CREATE TABLE sale_return_counter (
    singleton   boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    last_number bigint  NOT NULL DEFAULT 0 CHECK (last_number >= 0)
);

INSERT INTO sale_return_counter DEFAULT VALUES;

-- A void undoes a whole sale the same day; a return takes back some of its lines later. The sale itself never changes.
CREATE TABLE sale_return (
    id            uuid        PRIMARY KEY,
    number        bigint      NOT NULL UNIQUE CHECK (number > 0),
    sale_id       uuid        NOT NULL REFERENCES sale (id) ON DELETE RESTRICT,
    branch_id     uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    kind          text        NOT NULL CHECK (kind IN ('VOID', 'RETURN')),
    reason        text        NOT NULL CHECK (btrim(reason) <> '' AND length(reason) <= 200),
    total_cents   bigint      NOT NULL CHECK (total_cents >= 0),
    credit_cents  bigint      NOT NULL CHECK (credit_cents >= 0),
    refund_cents  bigint      NOT NULL CHECK (refund_cents >= 0),
    refund_method text        CHECK (refund_method IN ('CASH', 'YAPE', 'PLIN', 'TRANSFER', 'CARD')),
    recorded_by   uuid        NOT NULL,
    recorded_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT sale_return_adds_up CHECK (total_cents = credit_cents + refund_cents),
    CONSTRAINT sale_return_refund_has_method CHECK ((refund_cents > 0) = (refund_method IS NOT NULL))
);

CREATE INDEX sale_return_sale_idx ON sale_return (sale_id);
CREATE INDEX sale_return_branch_day_idx ON sale_return (branch_id, recorded_at DESC);
CREATE UNIQUE INDEX sale_return_single_void_idx ON sale_return (sale_id) WHERE kind = 'VOID';

CREATE TABLE sale_return_line (
    id             uuid    PRIMARY KEY DEFAULT uuidv7(),
    return_id      uuid    NOT NULL REFERENCES sale_return (id) ON DELETE RESTRICT,
    sale_line_id   uuid    NOT NULL REFERENCES sale_line (id) ON DELETE RESTRICT,
    quantity       bigint  NOT NULL CHECK (quantity > 0),
    base_quantity  bigint  NOT NULL CHECK (base_quantity > 0),
    amount_cents   bigint  NOT NULL CHECK (amount_cents >= 0),
    destination    text    NOT NULL CHECK (destination IN ('SHELF', 'DAMAGED')),
    CONSTRAINT sale_return_line_unique UNIQUE (return_id, sale_line_id)
);

CREATE INDEX sale_return_line_sale_line_idx ON sale_return_line (sale_line_id);

CREATE TABLE sale_return_line_serial (
    return_line_id uuid NOT NULL REFERENCES sale_return_line (id) ON DELETE RESTRICT,
    serial         text NOT NULL CHECK (btrim(serial) <> ''),
    PRIMARY KEY (return_line_id, serial)
);

CREATE TRIGGER sale_return_no_row_change BEFORE UPDATE OR DELETE ON sale_return
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER sale_return_no_truncate BEFORE TRUNCATE ON sale_return
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER sale_return_line_no_row_change BEFORE UPDATE OR DELETE ON sale_return_line
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER sale_return_line_no_truncate BEFORE TRUNCATE ON sale_return_line
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER sale_return_line_serial_no_row_change BEFORE UPDATE OR DELETE ON sale_return_line_serial
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER sale_return_line_serial_no_truncate BEFORE TRUNCATE ON sale_return_line_serial
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();

-- Goods back on the shelf enter the stock ledger, pointing to the sale they left with.
ALTER TABLE stock_movement
    ADD COLUMN source_operation_id uuid;

ALTER TABLE stock_movement
    DROP CONSTRAINT stock_movement_type_check,
    DROP CONSTRAINT stock_movement_direction;

ALTER TABLE stock_movement
    ADD CONSTRAINT stock_movement_type_check CHECK (type IN (
        'OPENING', 'PURCHASE', 'ADJUSTMENT_IN', 'ADJUSTMENT_OUT',
        'LOSS', 'EXPIRED', 'INTERNAL_USE', 'COUNT_GAIN', 'COUNT_LOSS', 'SALE', 'RETURN')),
    ADD CONSTRAINT stock_movement_direction CHECK (
        (type IN ('OPENING', 'PURCHASE', 'ADJUSTMENT_IN', 'COUNT_GAIN', 'RETURN') AND quantity > 0 AND value_cents >= 0)
        OR (type IN ('ADJUSTMENT_OUT', 'LOSS', 'EXPIRED', 'INTERNAL_USE', 'COUNT_LOSS', 'SALE') AND quantity < 0 AND value_cents <= 0)
    ),
    ADD CONSTRAINT stock_movement_return_has_source CHECK ((type = 'RETURN') = (source_operation_id IS NOT NULL));

CREATE INDEX stock_movement_source_idx ON stock_movement (source_operation_id) WHERE source_operation_id IS NOT NULL;

-- Money given back leaves the register by the method chosen.
ALTER TABLE cash_movement
    ADD COLUMN sale_return_id uuid REFERENCES sale_return (id) ON DELETE RESTRICT;

ALTER TABLE cash_movement
    DROP CONSTRAINT cash_movement_type_check,
    DROP CONSTRAINT cash_movement_manual_rules;

ALTER TABLE cash_movement
    ADD CONSTRAINT cash_movement_type_check CHECK (type IN ('SALE', 'COLLECTION', 'REFUND', 'SUPPLIER_PAYMENT', 'CASH_IN', 'CASH_OUT', 'FLOAT', 'EXPENSE')),
    ADD CONSTRAINT cash_movement_refund_matches CHECK ((type = 'REFUND') = (sale_return_id IS NOT NULL)),
    ADD CONSTRAINT cash_movement_refund_positive CHECK (type <> 'REFUND' OR amount_cents > 0),
    ADD CONSTRAINT cash_movement_manual_rules CHECK (
        type IN ('SALE', 'COLLECTION', 'REFUND')
        OR (method = 'CASH' AND amount_cents > 0 AND (
            (type IN ('CASH_IN', 'CASH_OUT') AND session_id IS NOT NULL AND note IS NOT NULL)
            OR (type = 'EXPENSE' AND session_id IS NULL AND note IS NOT NULL)
            OR (type = 'FLOAT' AND session_id IS NULL)
            OR type = 'SUPPLIER_PAYMENT'
        ))
    );

-- What is returned from a credit sale lowers the customer's debt.
ALTER TABLE customer_credit_movement
    ADD COLUMN sale_return_id uuid REFERENCES sale_return (id) ON DELETE RESTRICT;

ALTER TABLE customer_credit_movement DROP CONSTRAINT customer_credit_movement_type_check;

ALTER TABLE customer_credit_movement
    ADD CONSTRAINT customer_credit_movement_type_check CHECK (type IN ('CHARGE', 'PAYMENT', 'REVERSAL', 'RETURN')),
    ADD CONSTRAINT customer_credit_return_has_source CHECK ((type = 'RETURN') = (sale_return_id IS NOT NULL));
