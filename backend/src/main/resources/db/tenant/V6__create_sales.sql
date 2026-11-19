-- A sale is one more way for stock to leave the ledger.
ALTER TABLE stock_movement
    DROP CONSTRAINT stock_movement_type_check,
    DROP CONSTRAINT stock_movement_direction;

ALTER TABLE stock_movement
    ADD CONSTRAINT stock_movement_type_check CHECK (type IN (
        'OPENING', 'PURCHASE', 'ADJUSTMENT_IN', 'ADJUSTMENT_OUT',
        'LOSS', 'EXPIRED', 'INTERNAL_USE', 'COUNT_GAIN', 'COUNT_LOSS', 'SALE')),
    ADD CONSTRAINT stock_movement_direction CHECK (
        (type IN ('OPENING', 'PURCHASE', 'ADJUSTMENT_IN', 'COUNT_GAIN') AND quantity > 0 AND value_cents >= 0)
        OR (type IN ('ADJUSTMENT_OUT', 'LOSS', 'EXPIRED', 'INTERNAL_USE', 'COUNT_LOSS', 'SALE') AND quantity < 0 AND value_cents <= 0)
    );

-- How this business wants to sell.
CREATE TABLE sale_setting (
    singleton                 boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    allow_sale_without_stock  boolean NOT NULL DEFAULT true
);

INSERT INTO sale_setting DEFAULT VALUES;

-- Receipt numbers have no gaps, so a missing number always means something is wrong.
CREATE TABLE sale_counter (
    singleton   boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    last_number bigint  NOT NULL DEFAULT 0 CHECK (last_number >= 0)
);

INSERT INTO sale_counter DEFAULT VALUES;

CREATE TABLE sale (
    id             uuid        PRIMARY KEY,
    number         bigint      NOT NULL UNIQUE CHECK (number > 0),
    branch_id      uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    sold_by        uuid        NOT NULL,
    sold_at        timestamptz NOT NULL DEFAULT now(),
    subtotal_cents bigint      NOT NULL CHECK (subtotal_cents >= 0),
    discount_cents bigint      NOT NULL CHECK (discount_cents >= 0),
    total_cents    bigint      NOT NULL CHECK (total_cents >= 0),
    CONSTRAINT sale_total_adds_up CHECK (total_cents = subtotal_cents - discount_cents)
);

CREATE INDEX sale_branch_day_idx ON sale (branch_id, sold_at DESC);
CREATE INDEX sale_seller_day_idx ON sale (sold_by, sold_at DESC);

-- Names and prices are copied, so an old receipt never changes when the catalog does.
CREATE TABLE sale_line (
    id                    uuid    PRIMARY KEY,
    sale_id               uuid    NOT NULL REFERENCES sale (id) ON DELETE RESTRICT,
    position              integer NOT NULL CHECK (position >= 0),
    product_id            uuid    NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    variant_id            uuid    NOT NULL REFERENCES product_variant (id) ON DELETE RESTRICT,
    product_name          text    NOT NULL CHECK (btrim(product_name) <> ''),
    variant_name          text    NOT NULL CHECK (btrim(variant_name) <> ''),
    presentation_name     text    NOT NULL CHECK (btrim(presentation_name) <> ''),
    factor                bigint  NOT NULL CHECK (factor > 0),
    quantity              bigint  NOT NULL CHECK (quantity > 0),
    base_quantity         bigint  NOT NULL CHECK (base_quantity > 0),
    list_price_cents      bigint  NOT NULL CHECK (list_price_cents >= 0),
    unit_price_cents      bigint  NOT NULL CHECK (unit_price_cents >= 0),
    total_cents           bigint  NOT NULL CHECK (total_cents >= 0),
    cost_cents            bigint  NOT NULL CHECK (cost_cents >= 0),
    shortage_quantity     bigint  NOT NULL DEFAULT 0 CHECK (shortage_quantity >= 0),
    prescription_verified boolean NOT NULL DEFAULT false,
    CONSTRAINT sale_line_position_unique UNIQUE (sale_id, position),
    CONSTRAINT sale_line_price_not_raised CHECK (unit_price_cents <= list_price_cents),
    CONSTRAINT sale_line_shortage_fits CHECK (shortage_quantity <= base_quantity)
);

CREATE INDEX sale_line_product_idx ON sale_line (product_id);
CREATE INDEX sale_line_variant_idx ON sale_line (variant_id);

CREATE TABLE sale_line_serial (
    sale_line_id uuid NOT NULL REFERENCES sale_line (id) ON DELETE RESTRICT,
    serial       text NOT NULL CHECK (btrim(serial) <> ''),
    PRIMARY KEY (sale_line_id, serial)
);

CREATE TABLE sale_payment (
    id             uuid   PRIMARY KEY DEFAULT uuidv7(),
    sale_id        uuid   NOT NULL REFERENCES sale (id) ON DELETE RESTRICT,
    method         text   NOT NULL CHECK (method IN ('CASH', 'YAPE', 'PLIN', 'TRANSFER', 'CARD')),
    amount_cents   bigint NOT NULL CHECK (amount_cents >= 0),
    tendered_cents bigint CHECK (tendered_cents >= 0),
    change_cents   bigint NOT NULL DEFAULT 0 CHECK (change_cents >= 0),
    CONSTRAINT sale_payment_cash_details CHECK (
        (method = 'CASH' AND tendered_cents IS NOT NULL AND tendered_cents - change_cents = amount_cents)
        OR (method <> 'CASH' AND tendered_cents IS NULL AND change_cents = 0)
    )
);

CREATE INDEX sale_payment_sale_idx ON sale_payment (sale_id);

-- What was sold beyond the registered stock, for the owner to review.
CREATE TABLE sale_shortage (
    id           uuid        PRIMARY KEY DEFAULT uuidv7(),
    sale_line_id uuid        NOT NULL UNIQUE REFERENCES sale_line (id) ON DELETE RESTRICT,
    branch_id    uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    product_id   uuid        NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    variant_id   uuid        NOT NULL REFERENCES product_variant (id) ON DELETE RESTRICT,
    quantity     bigint      NOT NULL CHECK (quantity > 0),
    created_at   timestamptz NOT NULL DEFAULT now(),
    resolved_at  timestamptz,
    resolved_by  uuid,
    CONSTRAINT sale_shortage_resolution_complete CHECK ((resolved_at IS NULL) = (resolved_by IS NULL))
);

CREATE INDEX sale_shortage_pending_idx ON sale_shortage (branch_id, created_at DESC) WHERE resolved_at IS NULL;
CREATE INDEX sale_shortage_product_idx ON sale_shortage (product_id);
CREATE INDEX sale_shortage_variant_idx ON sale_shortage (variant_id);

CREATE TRIGGER sale_no_row_change BEFORE UPDATE OR DELETE ON sale
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER sale_no_truncate BEFORE TRUNCATE ON sale
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();

CREATE TRIGGER sale_line_no_row_change BEFORE UPDATE OR DELETE ON sale_line
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER sale_line_no_truncate BEFORE TRUNCATE ON sale_line
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();

CREATE TRIGGER sale_line_serial_no_row_change BEFORE UPDATE OR DELETE ON sale_line_serial
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER sale_line_serial_no_truncate BEFORE TRUNCATE ON sale_line_serial
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();

CREATE TRIGGER sale_payment_no_row_change BEFORE UPDATE OR DELETE ON sale_payment
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER sale_payment_no_truncate BEFORE TRUNCATE ON sale_payment
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
