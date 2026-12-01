-- Dishes a branch ran out of today. They leave the menu until the day ends; tomorrow they are back on their own.
CREATE TABLE sold_out_today (
    branch_id  uuid        NOT NULL REFERENCES branch (id),
    product_id uuid        NOT NULL REFERENCES product (id),
    day        date        NOT NULL,
    marked_by  uuid        NOT NULL,
    marked_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (branch_id, product_id, day)
);
