-- Sizes and colors (or any two qualities) that a product's variants combine, in the order people read them.
CREATE TABLE product_variant_axis (
    product_id uuid     NOT NULL REFERENCES product (id) ON DELETE CASCADE,
    position   smallint NOT NULL CHECK (position IN (0, 1)),
    name       text     NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 30),
    PRIMARY KEY (product_id, position)
);

-- One value per axis; products without axes keep a free name and no values.
ALTER TABLE product_variant
    ADD COLUMN axis_values text[] CHECK (axis_values IS NULL OR (cardinality(axis_values) BETWEEN 1 AND 2 AND array_position(axis_values, NULL) IS NULL));
