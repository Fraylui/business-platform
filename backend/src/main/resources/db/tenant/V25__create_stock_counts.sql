-- A guided count of a branch: people count what is on the shelves, the manager reviews the differences and confirms
-- them all at once. Each line keeps what the system said when it was counted, so sales made while counting are not
-- mistaken for losses.
CREATE TABLE stock_count (
    id           uuid        PRIMARY KEY DEFAULT uuidv7(),
    branch_id    uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    name         text        NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 80),
    status       text        NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CONFIRMED', 'CANCELLED')),
    started_by   uuid        NOT NULL,
    started_at   timestamptz NOT NULL DEFAULT now(),
    closed_by    uuid,
    closed_at    timestamptz,
    operation_id uuid,
    CONSTRAINT stock_count_closed CHECK ((status = 'OPEN') = (closed_at IS NULL AND closed_by IS NULL)),
    CONSTRAINT stock_count_confirmed CHECK ((status = 'CONFIRMED') = (operation_id IS NOT NULL))
);

-- One count at a time per branch, so two people never count the same shelf into two different results.
CREATE UNIQUE INDEX stock_count_one_open_idx ON stock_count (branch_id) WHERE status = 'OPEN';
CREATE INDEX stock_count_branch_idx ON stock_count (branch_id, started_at DESC);

CREATE TABLE stock_count_line (
    count_id   uuid        NOT NULL REFERENCES stock_count (id) ON DELETE CASCADE,
    variant_id uuid        NOT NULL REFERENCES product_variant (id) ON DELETE RESTRICT,
    product_id uuid        NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    counted    bigint      NOT NULL CHECK (counted >= 0),
    expected   bigint      NOT NULL CHECK (expected >= 0),
    counted_by uuid        NOT NULL,
    counted_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (count_id, variant_id)
);
