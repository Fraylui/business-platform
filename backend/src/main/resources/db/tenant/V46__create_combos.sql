-- A menu or combo: a service with a price and groups to choose from (Entrada, Segundo). Each option chosen is a dish
-- of its own that takes its stock or its recipe; the menu's price pays for all of them.
CREATE TABLE combo_group (
    id         uuid    PRIMARY KEY DEFAULT uuidv7(),
    product_id uuid    NOT NULL REFERENCES product (id),
    name       text    NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 40),
    position   integer NOT NULL CHECK (position >= 0),
    required   boolean NOT NULL DEFAULT true
);

CREATE INDEX combo_group_product_idx ON combo_group (product_id, position);

CREATE TABLE combo_option (
    group_id   uuid    NOT NULL REFERENCES combo_group (id) ON DELETE CASCADE,
    product_id uuid    NOT NULL REFERENCES product (id),
    position   integer NOT NULL CHECK (position >= 0),
    PRIMARY KEY (group_id, product_id)
);

-- The options chosen for a menu ride on the order as lines of their own, at no price, under the menu's line.
ALTER TABLE table_order_line ADD COLUMN parent_line_id uuid REFERENCES table_order_line (id);
