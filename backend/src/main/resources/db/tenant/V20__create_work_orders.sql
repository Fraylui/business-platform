-- How each workshop records the customer's approval.
CREATE TABLE work_order_setting (
    singleton         boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    require_signature boolean NOT NULL DEFAULT false
);

INSERT INTO work_order_setting DEFAULT VALUES;

CREATE TABLE work_order_counter (
    singleton   boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    last_number bigint  NOT NULL DEFAULT 0 CHECK (last_number >= 0)
);

INSERT INTO work_order_counter DEFAULT VALUES;

-- What was received, from whom and in what state. Only the customer's names and an optional phone are kept.
CREATE TABLE work_order (
    id               uuid        PRIMARY KEY,
    number           bigint      NOT NULL UNIQUE CHECK (number > 0),
    branch_id        uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    first_names      text        NOT NULL CHECK (btrim(first_names) <> '' AND length(first_names) <= 80),
    paternal_surname text        CHECK (paternal_surname IS NULL OR length(paternal_surname) <= 60),
    maternal_surname text        CHECK (maternal_surname IS NULL OR length(maternal_surname) <= 60),
    phone            text        CHECK (phone IS NULL OR phone ~ '^9[0-9]{8}$'),
    item_description text        NOT NULL CHECK (btrim(item_description) <> '' AND length(item_description) <= 120),
    plate            text        CHECK (plate IS NULL OR length(plate) <= 20),
    brand            text        CHECK (brand IS NULL OR length(brand) <= 60),
    model            text        CHECK (model IS NULL OR length(model) <= 60),
    mileage          integer     CHECK (mileage IS NULL OR mileage >= 0),
    serial           text        CHECK (serial IS NULL OR length(serial) <= 60),
    condition        text        CHECK (condition IS NULL OR length(condition) <= 500),
    accessories      text        CHECK (accessories IS NULL OR length(accessories) <= 300),
    problem          text        NOT NULL CHECK (btrim(problem) <> '' AND length(problem) <= 500),
    promised_on      date,
    received_by      uuid        NOT NULL,
    received_at      timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX work_order_branch_idx ON work_order (branch_id, received_at DESC);

-- Each job or part offered to the customer, at the price quoted then.
CREATE TABLE work_order_item (
    id                uuid        PRIMARY KEY,
    work_order_id     uuid        NOT NULL REFERENCES work_order (id) ON DELETE RESTRICT,
    position          integer     NOT NULL CHECK (position >= 0),
    product_id        uuid        NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    variant_id        uuid        NOT NULL REFERENCES product_variant (id) ON DELETE RESTRICT,
    presentation_id   uuid        NOT NULL,
    product_name      text        NOT NULL CHECK (btrim(product_name) <> ''),
    variant_name      text        NOT NULL CHECK (btrim(variant_name) <> ''),
    presentation_name text        NOT NULL CHECK (btrim(presentation_name) <> ''),
    quantity          bigint      NOT NULL CHECK (quantity > 0),
    list_price_cents  bigint      NOT NULL CHECK (list_price_cents >= 0),
    unit_price_cents  bigint      NOT NULL CHECK (unit_price_cents >= 0 AND unit_price_cents <= list_price_cents),
    total_cents       bigint      NOT NULL CHECK (total_cents >= 0),
    attended_by       uuid,
    added_by          uuid        NOT NULL,
    added_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT work_order_item_position_unique UNIQUE (work_order_id, position)
);

CREATE TABLE work_order_item_serial (
    item_id uuid NOT NULL REFERENCES work_order_item (id) ON DELETE RESTRICT,
    serial  text NOT NULL CHECK (btrim(serial) <> ''),
    PRIMARY KEY (item_id, serial)
);

-- The customer's answer for each item, once, and how it was given.
CREATE TABLE work_order_decision (
    item_id    uuid        PRIMARY KEY REFERENCES work_order_item (id) ON DELETE RESTRICT,
    decision   text        NOT NULL CHECK (decision IN ('APPROVED', 'DECLINED')),
    method     text        NOT NULL CHECK (method IN ('IN_PERSON', 'WHATSAPP', 'CALL', 'SIGNED')),
    note       text        CHECK (note IS NULL OR (btrim(note) <> '' AND length(note) <= 200)),
    decided_by uuid        NOT NULL,
    decided_at timestamptz NOT NULL DEFAULT now()
);

-- Each step of the job. The newest one is where the order stands; delivering points to the sale that charged it.
CREATE TABLE work_order_status (
    id            uuid        PRIMARY KEY DEFAULT uuidv7(),
    work_order_id uuid        NOT NULL REFERENCES work_order (id) ON DELETE RESTRICT,
    status        text        NOT NULL CHECK (status IN ('IN_PROGRESS', 'READY', 'DELIVERED', 'CANCELLED')),
    note          text        CHECK (note IS NULL OR (btrim(note) <> '' AND length(note) <= 200)),
    sale_id       uuid        UNIQUE REFERENCES sale (id) ON DELETE RESTRICT,
    recorded_by   uuid        NOT NULL,
    recorded_at   timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT work_order_status_delivered_is_sale CHECK ((status = 'DELIVERED') = (sale_id IS NOT NULL)),
    CONSTRAINT work_order_status_cancel_has_note CHECK (status <> 'CANCELLED' OR note IS NOT NULL)
);

CREATE INDEX work_order_status_order_idx ON work_order_status (work_order_id, recorded_at DESC);
CREATE UNIQUE INDEX work_order_single_end ON work_order_status (work_order_id) WHERE status IN ('DELIVERED', 'CANCELLED');

CREATE TRIGGER work_order_no_row_change BEFORE UPDATE OR DELETE ON work_order
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER work_order_no_truncate BEFORE TRUNCATE ON work_order
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER work_order_item_no_row_change BEFORE UPDATE OR DELETE ON work_order_item
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER work_order_item_no_truncate BEFORE TRUNCATE ON work_order_item
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER work_order_item_serial_no_row_change BEFORE UPDATE OR DELETE ON work_order_item_serial
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER work_order_item_serial_no_truncate BEFORE TRUNCATE ON work_order_item_serial
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER work_order_decision_no_row_change BEFORE UPDATE OR DELETE ON work_order_decision
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER work_order_decision_no_truncate BEFORE TRUNCATE ON work_order_decision
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER work_order_status_no_row_change BEFORE UPDATE OR DELETE ON work_order_status
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER work_order_status_no_truncate BEFORE TRUNCATE ON work_order_status
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
