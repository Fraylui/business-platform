-- Layaway numbers have no gaps, like sale numbers.
CREATE TABLE layaway_counter (
    singleton   boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    last_number bigint  NOT NULL DEFAULT 0 CHECK (last_number >= 0)
);

INSERT INTO layaway_counter DEFAULT VALUES;

-- Goods held for a customer who pays in installments. Only the customer's names are kept. Nothing here is ever edited:
-- payments and the way it ended are new rows.
CREATE TABLE layaway (
    id               uuid        PRIMARY KEY,
    number           bigint      NOT NULL UNIQUE CHECK (number > 0),
    branch_id        uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    first_names      text        NOT NULL CHECK (btrim(first_names) <> '' AND length(first_names) <= 80),
    paternal_surname text        CHECK (paternal_surname IS NULL OR (btrim(paternal_surname) <> '' AND length(paternal_surname) <= 60)),
    maternal_surname text        CHECK (maternal_surname IS NULL OR (btrim(maternal_surname) <> '' AND length(maternal_surname) <= 60)),
    total_cents      bigint      NOT NULL CHECK (total_cents > 0),
    due_on           date        NOT NULL,
    created_by       uuid        NOT NULL,
    created_at       timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX layaway_branch_idx ON layaway (branch_id, created_at DESC);

CREATE TABLE layaway_line (
    id                uuid    PRIMARY KEY,
    layaway_id        uuid    NOT NULL REFERENCES layaway (id) ON DELETE RESTRICT,
    position          integer NOT NULL CHECK (position >= 0),
    product_id        uuid    NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    variant_id        uuid    NOT NULL REFERENCES product_variant (id) ON DELETE RESTRICT,
    presentation_id   uuid    NOT NULL,
    product_name      text    NOT NULL CHECK (btrim(product_name) <> ''),
    variant_name      text    NOT NULL CHECK (btrim(variant_name) <> ''),
    presentation_name text    NOT NULL CHECK (btrim(presentation_name) <> ''),
    factor            bigint  NOT NULL CHECK (factor > 0),
    quantity          bigint  NOT NULL CHECK (quantity > 0),
    base_quantity     bigint  NOT NULL CHECK (base_quantity > 0),
    unit_price_cents  bigint  NOT NULL CHECK (unit_price_cents >= 0),
    total_cents       bigint  NOT NULL CHECK (total_cents >= 0),
    cost_cents        bigint  NOT NULL CHECK (cost_cents >= 0),
    CONSTRAINT layaway_line_position_unique UNIQUE (layaway_id, position)
);

CREATE TABLE layaway_line_serial (
    layaway_line_id uuid NOT NULL REFERENCES layaway_line (id) ON DELETE RESTRICT,
    serial          text NOT NULL CHECK (btrim(serial) <> ''),
    PRIMARY KEY (layaway_line_id, serial)
);

CREATE TABLE layaway_payment (
    id           uuid        PRIMARY KEY,
    layaway_id   uuid        NOT NULL REFERENCES layaway (id) ON DELETE RESTRICT,
    method       text        NOT NULL CHECK (method IN ('CASH', 'YAPE', 'PLIN', 'TRANSFER', 'CARD')),
    amount_cents bigint      NOT NULL CHECK (amount_cents > 0),
    recorded_by  uuid        NOT NULL,
    recorded_at  timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX layaway_payment_layaway_idx ON layaway_payment (layaway_id);

-- How a layaway ended: delivered as a sale, or cancelled giving back what was chosen.
CREATE TABLE layaway_close (
    layaway_id    uuid        PRIMARY KEY REFERENCES layaway (id) ON DELETE RESTRICT,
    kind          text        NOT NULL CHECK (kind IN ('DELIVERED', 'CANCELLED')),
    sale_id       uuid        UNIQUE REFERENCES sale (id) ON DELETE RESTRICT,
    reason        text        CHECK (reason IS NULL OR (btrim(reason) <> '' AND length(reason) <= 200)),
    refund_cents  bigint      NOT NULL DEFAULT 0 CHECK (refund_cents >= 0),
    refund_method text        CHECK (refund_method IN ('CASH', 'YAPE', 'PLIN', 'TRANSFER', 'CARD')),
    recorded_by   uuid        NOT NULL,
    recorded_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT layaway_close_delivered_is_sale CHECK ((kind = 'DELIVERED') = (sale_id IS NOT NULL)),
    CONSTRAINT layaway_close_cancel_has_reason CHECK ((kind = 'CANCELLED') = (reason IS NOT NULL)),
    CONSTRAINT layaway_close_refund_has_method CHECK ((refund_cents > 0) = (refund_method IS NOT NULL)),
    CONSTRAINT layaway_close_refund_only_cancelled CHECK (kind = 'CANCELLED' OR refund_cents = 0)
);

CREATE TRIGGER layaway_no_row_change BEFORE UPDATE OR DELETE ON layaway
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER layaway_no_truncate BEFORE TRUNCATE ON layaway
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER layaway_line_no_row_change BEFORE UPDATE OR DELETE ON layaway_line
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER layaway_line_no_truncate BEFORE TRUNCATE ON layaway_line
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER layaway_line_serial_no_row_change BEFORE UPDATE OR DELETE ON layaway_line_serial
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER layaway_line_serial_no_truncate BEFORE TRUNCATE ON layaway_line_serial
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER layaway_payment_no_row_change BEFORE UPDATE OR DELETE ON layaway_payment
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER layaway_payment_no_truncate BEFORE TRUNCATE ON layaway_payment
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER layaway_close_no_row_change BEFORE UPDATE OR DELETE ON layaway_close
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER layaway_close_no_truncate BEFORE TRUNCATE ON layaway_close
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();

-- Held goods leave the shelf so nobody else can buy them, and come back if the layaway is cancelled or delivered.
ALTER TABLE stock_movement
    DROP CONSTRAINT stock_movement_type_check,
    DROP CONSTRAINT stock_movement_direction,
    DROP CONSTRAINT stock_movement_return_has_source;

ALTER TABLE stock_movement
    ADD CONSTRAINT stock_movement_type_check CHECK (type IN (
        'OPENING', 'PURCHASE', 'ADJUSTMENT_IN', 'ADJUSTMENT_OUT', 'LOSS', 'EXPIRED', 'INTERNAL_USE', 'COUNT_GAIN', 'COUNT_LOSS', 'SALE', 'RETURN',
        'LAYAWAY', 'LAYAWAY_RELEASE')),
    ADD CONSTRAINT stock_movement_direction CHECK (
        (type IN ('OPENING', 'PURCHASE', 'ADJUSTMENT_IN', 'COUNT_GAIN', 'RETURN', 'LAYAWAY_RELEASE') AND quantity > 0 AND value_cents >= 0)
        OR (type IN ('ADJUSTMENT_OUT', 'LOSS', 'EXPIRED', 'INTERNAL_USE', 'COUNT_LOSS', 'SALE', 'LAYAWAY') AND quantity < 0 AND value_cents <= 0)
    ),
    ADD CONSTRAINT stock_movement_return_has_source CHECK ((type IN ('RETURN', 'LAYAWAY_RELEASE')) = (source_operation_id IS NOT NULL));

-- Installments enter the register by their method; a cancelled layaway gives money back.
ALTER TABLE cash_movement
    ADD COLUMN layaway_payment_id uuid REFERENCES layaway_payment (id) ON DELETE RESTRICT,
    ADD COLUMN layaway_id uuid REFERENCES layaway (id) ON DELETE RESTRICT;

ALTER TABLE cash_movement
    DROP CONSTRAINT cash_movement_type_check,
    DROP CONSTRAINT cash_movement_manual_rules;

ALTER TABLE cash_movement
    ADD CONSTRAINT cash_movement_type_check CHECK (type IN (
        'SALE', 'COLLECTION', 'REFUND', 'LAYAWAY_PAYMENT', 'LAYAWAY_REFUND', 'SUPPLIER_PAYMENT', 'CASH_IN', 'CASH_OUT', 'FLOAT', 'EXPENSE')),
    ADD CONSTRAINT cash_movement_layaway_payment_matches CHECK ((type = 'LAYAWAY_PAYMENT') = (layaway_payment_id IS NOT NULL)),
    ADD CONSTRAINT cash_movement_layaway_refund_matches CHECK ((type = 'LAYAWAY_REFUND') = (layaway_id IS NOT NULL)),
    ADD CONSTRAINT cash_movement_layaway_positive CHECK (type NOT IN ('LAYAWAY_PAYMENT', 'LAYAWAY_REFUND') OR amount_cents > 0),
    ADD CONSTRAINT cash_movement_manual_rules CHECK (
        type IN ('SALE', 'COLLECTION', 'REFUND', 'LAYAWAY_PAYMENT', 'LAYAWAY_REFUND')
        OR (method = 'CASH' AND amount_cents > 0 AND (
            (type IN ('CASH_IN', 'CASH_OUT') AND session_id IS NOT NULL AND note IS NOT NULL)
            OR (type = 'EXPENSE' AND session_id IS NULL AND note IS NOT NULL)
            OR (type = 'FLOAT' AND session_id IS NULL)
            OR type = 'SUPPLIER_PAYMENT'
        ))
    );
