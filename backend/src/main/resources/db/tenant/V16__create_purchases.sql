-- Whether this business recovers the IGV of its purchases. When it does, stock enters without the IGV.
CREATE TABLE purchase_setting (
    singleton       boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    uses_tax_credit boolean NOT NULL DEFAULT false
);

INSERT INTO purchase_setting DEFAULT VALUES;

-- Purchase numbers have no gaps, like sale numbers.
CREATE TABLE purchase_counter (
    singleton   boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    last_number bigint  NOT NULL DEFAULT 0 CHECK (last_number >= 0)
);

INSERT INTO purchase_counter DEFAULT VALUES;

-- What was bought, from whom and with which receipt. A purchase is never edited; a correction is a new record.
CREATE TABLE purchase (
    id              uuid        PRIMARY KEY,
    number          bigint      NOT NULL UNIQUE CHECK (number > 0),
    supplier_id     uuid        REFERENCES supplier (id) ON DELETE RESTRICT,
    branch_id       uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    purchased_on    date        NOT NULL,
    document_type   text        CHECK (document_type IN ('INVOICE', 'RECEIPT', 'DELIVERY_NOTE', 'SALE_NOTE')),
    document_series text        CHECK (document_series ~ '^[A-Z0-9]{1,4}$'),
    document_number text        CHECK (document_number ~ '^[0-9]{1,10}$'),
    total_cents     bigint      NOT NULL CHECK (total_cents >= 0),
    tax_cents       bigint      NOT NULL DEFAULT 0 CHECK (tax_cents >= 0 AND tax_cents <= total_cents),
    due_on          date,
    note            text        CHECK (note IS NULL OR (btrim(note) <> '' AND length(note) <= 200)),
    recorded_by     uuid        NOT NULL,
    recorded_at     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT purchase_document_complete CHECK ((document_type IS NULL) = (document_number IS NULL)),
    CONSTRAINT purchase_series_needs_document CHECK (document_series IS NULL OR document_type IS NOT NULL),
    CONSTRAINT purchase_credit_needs_supplier CHECK (due_on IS NULL OR supplier_id IS NOT NULL),
    CONSTRAINT purchase_tax_only_on_invoices CHECK (tax_cents = 0 OR document_type = 'INVOICE')
);

CREATE INDEX purchase_branch_day_idx ON purchase (branch_id, purchased_on DESC);
CREATE INDEX purchase_supplier_idx ON purchase (supplier_id, purchased_on DESC) WHERE supplier_id IS NOT NULL;
CREATE UNIQUE INDEX purchase_document_idx ON purchase (supplier_id, document_type, coalesce(document_series, ''), document_number)
    WHERE document_number IS NOT NULL AND supplier_id IS NOT NULL;

-- Names are copied, so an old purchase never changes when the catalog does.
CREATE TABLE purchase_line (
    id                uuid    PRIMARY KEY DEFAULT uuidv7(),
    purchase_id       uuid    NOT NULL REFERENCES purchase (id) ON DELETE RESTRICT,
    position          integer NOT NULL CHECK (position >= 0),
    product_id        uuid    NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    variant_id        uuid    NOT NULL REFERENCES product_variant (id) ON DELETE RESTRICT,
    presentation_id   uuid    NOT NULL REFERENCES product_presentation (id) ON DELETE RESTRICT,
    product_name      text    NOT NULL CHECK (btrim(product_name) <> ''),
    presentation_name text    NOT NULL CHECK (btrim(presentation_name) <> ''),
    quantity          bigint  NOT NULL CHECK (quantity > 0),
    base_quantity     bigint  NOT NULL CHECK (base_quantity > 0),
    total_cents       bigint  NOT NULL CHECK (total_cents >= 0),
    cost_cents        bigint  NOT NULL CHECK (cost_cents >= 0 AND cost_cents <= total_cents),
    CONSTRAINT purchase_line_position_unique UNIQUE (purchase_id, position)
);

CREATE INDEX purchase_line_product_idx ON purchase_line (product_id);

-- Every payment to a supplier, the one at purchase time included. What is owed is always the total minus these.
CREATE TABLE purchase_payment (
    id            uuid        PRIMARY KEY DEFAULT uuidv7(),
    purchase_id   uuid        NOT NULL REFERENCES purchase (id) ON DELETE RESTRICT,
    amount_cents  bigint      NOT NULL CHECK (amount_cents > 0),
    method        text        NOT NULL CHECK (method IN ('CASH', 'YAPE', 'PLIN', 'TRANSFER', 'CARD')),
    from_register boolean     NOT NULL DEFAULT false,
    branch_id     uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    note          text        CHECK (note IS NULL OR btrim(note) <> ''),
    recorded_by   uuid        NOT NULL,
    paid_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT purchase_payment_register_is_cash CHECK (NOT from_register OR method = 'CASH')
);

CREATE INDEX purchase_payment_purchase_idx ON purchase_payment (purchase_id);

CREATE TRIGGER purchase_no_row_change BEFORE UPDATE OR DELETE ON purchase
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER purchase_no_truncate BEFORE TRUNCATE ON purchase
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER purchase_line_no_row_change BEFORE UPDATE OR DELETE ON purchase_line
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER purchase_line_no_truncate BEFORE TRUNCATE ON purchase_line
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER purchase_payment_no_row_change BEFORE UPDATE OR DELETE ON purchase_payment
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER purchase_payment_no_truncate BEFORE TRUNCATE ON purchase_payment
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();

-- Cash taken from the drawer to pay a supplier.
ALTER TABLE cash_movement
    ADD COLUMN purchase_payment_id uuid REFERENCES purchase_payment (id) ON DELETE RESTRICT;

ALTER TABLE cash_movement
    DROP CONSTRAINT cash_movement_type_check,
    DROP CONSTRAINT cash_movement_manual_rules;

ALTER TABLE cash_movement
    ADD CONSTRAINT cash_movement_type_check CHECK (type IN ('SALE', 'COLLECTION', 'SUPPLIER_PAYMENT', 'CASH_IN', 'CASH_OUT', 'FLOAT', 'EXPENSE')),
    ADD CONSTRAINT cash_movement_supplier_payment_matches CHECK ((type = 'SUPPLIER_PAYMENT') = (purchase_payment_id IS NOT NULL)),
    ADD CONSTRAINT cash_movement_manual_rules CHECK (
        type IN ('SALE', 'COLLECTION')
        OR (method = 'CASH' AND amount_cents > 0 AND (
            (type IN ('CASH_IN', 'CASH_OUT') AND session_id IS NOT NULL AND note IS NOT NULL)
            OR (type = 'EXPENSE' AND session_id IS NULL AND note IS NOT NULL)
            OR (type = 'FLOAT' AND session_id IS NULL)
            OR type = 'SUPPLIER_PAYMENT'
        ))
    );

CREATE UNIQUE INDEX cash_movement_purchase_payment_idx ON cash_movement (purchase_payment_id) WHERE purchase_payment_id IS NOT NULL;
