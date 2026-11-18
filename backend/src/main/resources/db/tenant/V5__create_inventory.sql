-- What the business sells. Stock is never stored here: it comes from the movement ledger.
CREATE TABLE product_line (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    name       text        NOT NULL CHECK (btrim(name) <> ''),
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX product_line_name_idx ON product_line (lower(name));

CREATE TABLE product (
    id                    uuid        PRIMARY KEY DEFAULT uuidv7(),
    kind                  text        NOT NULL CHECK (kind IN ('PRODUCT', 'SERVICE')),
    name                  text        NOT NULL CHECK (btrim(name) <> ''),
    brand                 text        CHECK (brand IS NULL OR btrim(brand) <> ''),
    search_text           text        NOT NULL CHECK (btrim(search_text) <> ''),
    line_id               uuid        REFERENCES product_line (id) ON DELETE RESTRICT,
    unit                  text        NOT NULL CHECK (unit IN ('UNIT', 'KILOGRAM', 'LITER', 'METER')),
    tracking              text        NOT NULL CHECK (tracking IN ('NONE', 'LOT', 'SERIAL')),
    serial_kind           text        CHECK (serial_kind IN ('GENERIC', 'IMEI')),
    minimum_stock         bigint      NOT NULL DEFAULT 0 CHECK (minimum_stock >= 0),
    warranty_months       integer     CHECK (warranty_months BETWEEN 1 AND 240),
    compatibility         text        CHECK (compatibility IS NULL OR btrim(compatibility) <> ''),
    requires_prescription boolean     NOT NULL DEFAULT false,
    status                text        NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    version               integer     NOT NULL DEFAULT 1 CHECK (version > 0),
    created_at            timestamptz NOT NULL DEFAULT now(),
    updated_at            timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT product_serial_kind_matches CHECK ((tracking = 'SERIAL') = (serial_kind IS NOT NULL)),
    CONSTRAINT product_service_has_no_stock CHECK (kind = 'PRODUCT' OR (tracking = 'NONE' AND minimum_stock = 0)),
    CONSTRAINT product_serial_is_counted CHECK (tracking <> 'SERIAL' OR unit = 'UNIT')
);

CREATE UNIQUE INDEX product_active_name_idx ON product (search_text) WHERE status = 'ACTIVE';
CREATE INDEX product_listing_idx ON product (status, search_text, id);
CREATE INDEX product_line_idx ON product (line_id);

-- Every product has at least one variant, so stock always has the same shape.
CREATE TABLE product_variant (
    id         uuid    PRIMARY KEY DEFAULT uuidv7(),
    product_id uuid    NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    name       text    NOT NULL CHECK (btrim(name) <> ''),
    is_default boolean NOT NULL DEFAULT false,
    position   integer NOT NULL DEFAULT 0 CHECK (position >= 0)
);

CREATE UNIQUE INDEX product_variant_name_idx ON product_variant (product_id, lower(name));
CREATE UNIQUE INDEX product_variant_default_idx ON product_variant (product_id) WHERE is_default;

-- How it is sold: one pill, a blister or a box all draw from the same stock.
CREATE TABLE product_presentation (
    id          uuid    PRIMARY KEY DEFAULT uuidv7(),
    product_id  uuid    NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    name        text    NOT NULL CHECK (btrim(name) <> ''),
    factor      bigint  NOT NULL CHECK (factor > 0),
    price_cents bigint  NOT NULL CHECK (price_cents >= 0),
    is_default  boolean NOT NULL DEFAULT false,
    position    integer NOT NULL DEFAULT 0 CHECK (position >= 0)
);

CREATE UNIQUE INDEX product_presentation_name_idx ON product_presentation (product_id, lower(name));
CREATE UNIQUE INDEX product_presentation_default_idx ON product_presentation (product_id) WHERE is_default;

-- One table for every barcode, so the same code can never point to two things.
CREATE TABLE product_barcode (
    code            text PRIMARY KEY CHECK (code ~ '^[0-9A-Za-z-]{4,32}$'),
    product_id      uuid NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    variant_id      uuid REFERENCES product_variant (id) ON DELETE CASCADE,
    presentation_id uuid REFERENCES product_presentation (id) ON DELETE CASCADE,
    CONSTRAINT product_barcode_single_target CHECK (num_nonnulls(variant_id, presentation_id) = 1)
);

CREATE INDEX product_barcode_product_idx ON product_barcode (product_id);
CREATE INDEX product_barcode_variant_idx ON product_barcode (variant_id);
CREATE INDEX product_barcode_presentation_idx ON product_barcode (presentation_id);

CREATE TABLE stock_location (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    branch_id  uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    name       text        NOT NULL CHECK (btrim(name) <> ''),
    is_default boolean     NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX stock_location_name_idx ON stock_location (branch_id, lower(name));
CREATE UNIQUE INDEX stock_location_default_idx ON stock_location (branch_id) WHERE is_default;

CREATE FUNCTION create_default_stock_location() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    INSERT INTO stock_location (branch_id, name, is_default) VALUES (NEW.id, 'Principal', true);
    RETURN NEW;
END;
$$;

CREATE TRIGGER branch_default_stock_location
    AFTER INSERT ON branch
    FOR EACH ROW EXECUTE FUNCTION create_default_stock_location();

INSERT INTO stock_location (branch_id, name, is_default)
SELECT id, 'Principal', true FROM branch;

CREATE TABLE stock_lot (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    product_id uuid        NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    code       text        NOT NULL CHECK (btrim(code) <> ''),
    expires_on date,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT stock_lot_code_unique UNIQUE (product_id, code)
);

CREATE INDEX stock_lot_expiry_idx ON stock_lot (expires_on);

CREATE TABLE stock_serial (
    id          uuid PRIMARY KEY DEFAULT uuidv7(),
    product_id  uuid NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    variant_id  uuid NOT NULL REFERENCES product_variant (id) ON DELETE RESTRICT,
    location_id uuid REFERENCES stock_location (id) ON DELETE RESTRICT,
    serial      text NOT NULL CHECK (btrim(serial) <> ''),
    status      text NOT NULL CHECK (status IN ('IN_STOCK', 'OUT')),
    CONSTRAINT stock_serial_unique UNIQUE (product_id, serial),
    CONSTRAINT stock_serial_location_matches CHECK ((status = 'IN_STOCK') = (location_id IS NOT NULL))
);

CREATE INDEX stock_serial_variant_idx ON stock_serial (variant_id, status);
CREATE INDEX stock_serial_location_idx ON stock_serial (location_id);

-- The current total of the ledger, kept in the same transaction as each movement.
CREATE TABLE stock_balance (
    id          uuid        PRIMARY KEY DEFAULT uuidv7(),
    product_id  uuid        NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    variant_id  uuid        NOT NULL REFERENCES product_variant (id) ON DELETE RESTRICT,
    location_id uuid        NOT NULL REFERENCES stock_location (id) ON DELETE RESTRICT,
    lot_id      uuid        REFERENCES stock_lot (id) ON DELETE RESTRICT,
    quantity    bigint      NOT NULL DEFAULT 0 CHECK (quantity >= 0),
    value_cents bigint      NOT NULL DEFAULT 0 CHECK (value_cents >= 0),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT stock_balance_unique UNIQUE NULLS NOT DISTINCT (variant_id, location_id, lot_id)
);

CREATE INDEX stock_balance_product_idx ON stock_balance (product_id);
CREATE INDEX stock_balance_location_idx ON stock_balance (location_id);
CREATE INDEX stock_balance_lot_idx ON stock_balance (lot_id);

-- Every change of stock is one row that can never be edited or removed.
CREATE TABLE stock_movement (
    id            uuid        PRIMARY KEY DEFAULT uuidv7(),
    operation_id  uuid        NOT NULL,
    occurred_at   timestamptz NOT NULL DEFAULT now(),
    type          text        NOT NULL CHECK (type IN (
                                  'OPENING', 'PURCHASE', 'ADJUSTMENT_IN', 'ADJUSTMENT_OUT',
                                  'LOSS', 'EXPIRED', 'INTERNAL_USE', 'COUNT_GAIN', 'COUNT_LOSS')),
    product_id    uuid        NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    variant_id    uuid        NOT NULL REFERENCES product_variant (id) ON DELETE RESTRICT,
    location_id   uuid        NOT NULL REFERENCES stock_location (id) ON DELETE RESTRICT,
    lot_id        uuid        REFERENCES stock_lot (id) ON DELETE RESTRICT,
    serial_id     uuid        REFERENCES stock_serial (id) ON DELETE RESTRICT,
    quantity      bigint      NOT NULL CHECK (quantity <> 0),
    value_cents   bigint      NOT NULL,
    balance_after bigint      NOT NULL CHECK (balance_after >= 0),
    note          text        CHECK (note IS NULL OR btrim(note) <> ''),
    actor_id      uuid        NOT NULL,
    CONSTRAINT stock_movement_direction CHECK (
        (type IN ('OPENING', 'PURCHASE', 'ADJUSTMENT_IN', 'COUNT_GAIN') AND quantity > 0 AND value_cents >= 0)
        OR (type IN ('ADJUSTMENT_OUT', 'LOSS', 'EXPIRED', 'INTERNAL_USE', 'COUNT_LOSS') AND quantity < 0 AND value_cents <= 0)
    )
);

CREATE INDEX stock_movement_product_idx ON stock_movement (product_id, id DESC);
CREATE INDEX stock_movement_operation_idx ON stock_movement (operation_id);
CREATE INDEX stock_movement_variant_idx ON stock_movement (variant_id);
CREATE INDEX stock_movement_location_idx ON stock_movement (location_id);
CREATE INDEX stock_movement_lot_idx ON stock_movement (lot_id);
CREATE INDEX stock_movement_serial_idx ON stock_movement (serial_id);

-- Who changed a price, from what amount to what amount.
CREATE TABLE product_price_change (
    id                uuid        PRIMARY KEY DEFAULT uuidv7(),
    product_id        uuid        NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    presentation_name text        NOT NULL CHECK (btrim(presentation_name) <> ''),
    old_price_cents   bigint      CHECK (old_price_cents >= 0),
    new_price_cents   bigint      NOT NULL CHECK (new_price_cents >= 0),
    actor_id          uuid        NOT NULL,
    changed_at        timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX product_price_change_product_idx ON product_price_change (product_id, id DESC);

CREATE FUNCTION reject_ledger_change() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION '% is append-only', TG_TABLE_NAME USING ERRCODE = 'integrity_constraint_violation';
END;
$$;

CREATE TRIGGER stock_movement_no_row_change
    BEFORE UPDATE OR DELETE ON stock_movement
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();

CREATE TRIGGER stock_movement_no_truncate
    BEFORE TRUNCATE ON stock_movement
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();

CREATE TRIGGER product_price_change_no_row_change
    BEFORE UPDATE OR DELETE ON product_price_change
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();

CREATE TRIGGER product_price_change_no_truncate
    BEFORE TRUNCATE ON product_price_change
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();

-- How early this business wants to hear about products close to expiring.
CREATE TABLE inventory_setting (
    singleton         boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    expiry_alert_days integer NOT NULL DEFAULT 90 CHECK (expiry_alert_days BETWEEN 1 AND 1095)
);

INSERT INTO inventory_setting DEFAULT VALUES;

-- Businesses created before this permission existed receive it on their starting roles.
INSERT INTO role_permission (role_id, permission, scope)
SELECT id, 'PRODUCT_MANAGE', CASE WHEN template_code IN ('OWNER', 'ADMINISTRATOR') THEN 'ALL' ELSE 'BRANCH' END
FROM role
WHERE template_code IN ('OWNER', 'ADMINISTRATOR', 'MANAGER', 'WAREHOUSE')
ON CONFLICT DO NOTHING;
