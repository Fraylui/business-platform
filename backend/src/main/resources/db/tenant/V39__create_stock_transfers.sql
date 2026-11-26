-- Transfer numbers have their own count and never repeat.
CREATE TABLE transfer_counter (
    singleton   boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    last_number bigint  NOT NULL DEFAULT 0 CHECK (last_number >= 0)
);

INSERT INTO transfer_counter DEFAULT VALUES;

-- Goods sent from one branch to another. While on their way they are in no branch's stock.
CREATE TABLE stock_transfer (
    id                 uuid        PRIMARY KEY,
    number             bigint      NOT NULL UNIQUE CHECK (number > 0),
    from_branch_id     uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    to_branch_id       uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    status             text        NOT NULL DEFAULT 'IN_TRANSIT' CHECK (status IN ('IN_TRANSIT', 'RECEIVED', 'RECEIVED_SHORT', 'CANCELLED')),
    note               text        CHECK (note IS NULL OR (btrim(note) <> '' AND char_length(note) <= 200)),
    sent_by            uuid        NOT NULL,
    sent_at            timestamptz NOT NULL DEFAULT now(),
    send_operation_id  uuid        NOT NULL UNIQUE,
    closed_by          uuid,
    closed_at          timestamptz,
    close_operation_id uuid        UNIQUE,
    CONSTRAINT stock_transfer_route CHECK (from_branch_id <> to_branch_id),
    CONSTRAINT stock_transfer_closed CHECK (
        (status = 'IN_TRANSIT') = (closed_at IS NULL AND closed_by IS NULL AND close_operation_id IS NULL))
);

CREATE INDEX stock_transfer_from_idx ON stock_transfer (from_branch_id, number DESC);
CREATE INDEX stock_transfer_to_idx ON stock_transfer (to_branch_id, number DESC);
CREATE INDEX stock_transfer_in_transit_idx ON stock_transfer (to_branch_id) WHERE status = 'IN_TRANSIT';

-- Names are kept as they were sent, so the document reads the same if the product is renamed later.
CREATE TABLE stock_transfer_line (
    id                uuid    PRIMARY KEY,
    transfer_id       uuid    NOT NULL REFERENCES stock_transfer (id) ON DELETE RESTRICT,
    position          integer NOT NULL CHECK (position >= 0),
    product_id        uuid    NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    variant_id        uuid    NOT NULL REFERENCES product_variant (id) ON DELETE RESTRICT,
    presentation_id   uuid    NOT NULL REFERENCES product_presentation (id) ON DELETE RESTRICT,
    product_name      text    NOT NULL CHECK (btrim(product_name) <> ''),
    variant_name      text    NOT NULL CHECK (btrim(variant_name) <> ''),
    presentation_name text    NOT NULL CHECK (btrim(presentation_name) <> ''),
    factor            bigint  NOT NULL CHECK (factor > 0),
    quantity          bigint  NOT NULL CHECK (quantity > 0),
    base_quantity     bigint  NOT NULL CHECK (base_quantity > 0),
    value_cents       bigint  NOT NULL CHECK (value_cents >= 0),
    received_quantity bigint,
    reason            text    CHECK (reason IS NULL OR (btrim(reason) <> '' AND char_length(reason) <= 120)),
    CONSTRAINT stock_transfer_line_position UNIQUE (transfer_id, position),
    CONSTRAINT stock_transfer_line_received CHECK (received_quantity IS NULL OR received_quantity BETWEEN 0 AND quantity),
    CONSTRAINT stock_transfer_line_reason CHECK (
        (received_quantity IS NOT NULL AND received_quantity < quantity) = (reason IS NOT NULL))
);

CREATE INDEX stock_transfer_line_product_idx ON stock_transfer_line (product_id);

-- The units tracked by serial that travel in a line; received stays null until the transfer is received.
CREATE TABLE stock_transfer_serial (
    line_id   uuid    NOT NULL REFERENCES stock_transfer_line (id) ON DELETE RESTRICT,
    serial_id uuid    NOT NULL REFERENCES stock_serial (id) ON DELETE RESTRICT,
    received  boolean,
    PRIMARY KEY (line_id, serial_id)
);

-- Three more ways for stock to move: out to the road, in from it, and lost on it.
ALTER TABLE stock_movement
    DROP CONSTRAINT stock_movement_type_check,
    DROP CONSTRAINT stock_movement_direction,
    DROP CONSTRAINT stock_movement_return_has_source;

ALTER TABLE stock_movement
    ADD CONSTRAINT stock_movement_type_check CHECK (type IN (
        'OPENING', 'PURCHASE', 'ADJUSTMENT_IN', 'ADJUSTMENT_OUT', 'LOSS', 'EXPIRED', 'INTERNAL_USE', 'COUNT_GAIN', 'COUNT_LOSS', 'SALE', 'RETURN',
        'LAYAWAY', 'LAYAWAY_RELEASE', 'TRANSFER_OUT', 'TRANSFER_IN', 'TRANSFER_LOSS')),
    ADD CONSTRAINT stock_movement_direction CHECK (
        (type IN ('OPENING', 'PURCHASE', 'ADJUSTMENT_IN', 'COUNT_GAIN', 'RETURN', 'LAYAWAY_RELEASE', 'TRANSFER_IN') AND quantity > 0 AND value_cents >= 0)
        OR (type IN ('ADJUSTMENT_OUT', 'LOSS', 'EXPIRED', 'INTERNAL_USE', 'COUNT_LOSS', 'SALE', 'LAYAWAY', 'TRANSFER_OUT', 'TRANSFER_LOSS')
            AND quantity < 0 AND value_cents <= 0)
    ),
    ADD CONSTRAINT stock_movement_return_has_source CHECK (
        (type IN ('RETURN', 'LAYAWAY_RELEASE', 'TRANSFER_IN')) = (source_operation_id IS NOT NULL));

-- Businesses created before this version get the new permission in their starting roles.
INSERT INTO role_permission (role_id, permission, scope)
SELECT r.id, p.permission, p.scope
FROM role r
JOIN (VALUES ('OWNER', 'STOCK_TRANSFER', 'ALL'), ('ADMINISTRATOR', 'STOCK_TRANSFER', 'ALL'), ('MANAGER', 'STOCK_TRANSFER', 'BRANCH')) AS p (template, permission, scope)
  ON r.template_code = p.template
ON CONFLICT DO NOTHING;
