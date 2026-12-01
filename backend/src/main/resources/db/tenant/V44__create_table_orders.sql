-- An order kept open while the customer eats: at a table or to take away. Each round goes to the kitchen; each line
-- is charged once, in one sale or split among several.
CREATE TABLE table_order_counter (
    singleton   boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    last_number bigint  NOT NULL DEFAULT 0 CHECK (last_number >= 0)
);

INSERT INTO table_order_counter DEFAULT VALUES;

-- Takeaway numbers start again at 1 every day in every branch.
CREATE TABLE takeaway_counter (
    branch_id   uuid    NOT NULL REFERENCES branch (id),
    day         date    NOT NULL,
    last_number integer NOT NULL CHECK (last_number > 0),
    PRIMARY KEY (branch_id, day)
);

CREATE TABLE table_order (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    number          bigint      NOT NULL UNIQUE CHECK (number > 0),
    branch_id       uuid        NOT NULL REFERENCES branch (id),
    table_id        uuid        REFERENCES dining_table (id),
    takeaway_number integer     CHECK (takeaway_number > 0),
    customer_name   text        CHECK (customer_name IS NULL OR (btrim(customer_name) <> '' AND length(customer_name) <= 60)),
    waiter_id       uuid        NOT NULL,
    status          text        NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED', 'VOID')),
    rounds          integer     NOT NULL DEFAULT 0 CHECK (rounds >= 0),
    opened_at       timestamptz NOT NULL DEFAULT now(),
    closed_at       timestamptz,
    CONSTRAINT table_order_table_or_takeaway CHECK ((table_id IS NULL) <> (takeaway_number IS NULL)),
    CONSTRAINT table_order_closed_has_time CHECK ((status = 'OPEN') = (closed_at IS NULL))
);

-- One open order per table: a second waiter opening the same table finds the first order.
CREATE UNIQUE INDEX table_order_open_table_idx ON table_order (table_id) WHERE status = 'OPEN';
CREATE INDEX table_order_branch_idx ON table_order (branch_id, status, opened_at);

CREATE TABLE table_order_line (
    id                uuid        PRIMARY KEY DEFAULT uuidv7(),
    order_id          uuid        NOT NULL REFERENCES table_order (id),
    round             integer     NOT NULL CHECK (round > 0),
    product_id        uuid        NOT NULL REFERENCES product (id),
    variant_id        uuid        NOT NULL REFERENCES product_variant (id),
    presentation_id   uuid        NOT NULL REFERENCES product_presentation (id),
    item_name         text        NOT NULL CHECK (btrim(item_name) <> ''),
    factor            bigint      NOT NULL CHECK (factor > 0),
    quantity          bigint      NOT NULL CHECK (quantity > 0 AND quantity <= 1000000000),
    base_quantity     bigint      NOT NULL CHECK (base_quantity > 0),
    unit_price_cents  bigint      NOT NULL CHECK (unit_price_cents >= 0),
    note              text        CHECK (note IS NULL OR (btrim(note) <> '' AND length(note) <= 120)),
    status            text        NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CHARGED', 'VOID')),
    kitchen_status    text        NOT NULL DEFAULT 'PENDING' CHECK (kitchen_status IN ('PENDING', 'READY')),
    takes_stock       boolean     NOT NULL DEFAULT true,
    stock_taken       boolean     NOT NULL DEFAULT false,
    stock_cost_cents  bigint      NOT NULL DEFAULT 0 CHECK (stock_cost_cents >= 0),
    sale_id           uuid        REFERENCES sale (id),
    void_reason       text        CHECK (void_reason IS NULL OR (btrim(void_reason) <> '' AND length(void_reason) <= 120)),
    cooked            boolean,
    voided_by         uuid,
    voided_at         timestamptz,
    added_by          uuid        NOT NULL,
    added_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT table_order_line_charged_has_sale CHECK ((status = 'CHARGED') = (sale_id IS NOT NULL)),
    CONSTRAINT table_order_line_void_has_reason CHECK ((status = 'VOID') = (void_reason IS NOT NULL))
);

CREATE INDEX table_order_line_order_idx ON table_order_line (order_id, round);
CREATE INDEX table_order_line_kitchen_idx ON table_order_line (kitchen_status, added_at) WHERE kitchen_status = 'PENDING' AND status <> 'VOID';

-- A sale line charged from an order whose stock already left at the kitchen names the operation that took it, so a
-- return finds the same lots. Sale lines never change, so this lives beside them.
CREATE TABLE sale_line_stock_operation (
    sale_line_id uuid PRIMARY KEY REFERENCES sale_line (id),
    operation_id uuid NOT NULL
);
