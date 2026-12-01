-- What one base unit of a dish takes from stock. quantity is in thousandths of the ingredient's own base unit, like
-- every stock quantity: 250 is a quarter of a chicken, 150 is 0.15 kg of potatoes.
CREATE TABLE recipe_line (
    product_id    uuid    NOT NULL REFERENCES product (id),
    ingredient_id uuid    NOT NULL REFERENCES product (id),
    variant_id    uuid    NOT NULL REFERENCES product_variant (id),
    quantity      bigint  NOT NULL CHECK (quantity > 0 AND quantity <= 1000000000),
    position      integer NOT NULL CHECK (position >= 0),
    PRIMARY KEY (product_id, variant_id),
    CHECK (product_id <> ingredient_id)
);

CREATE INDEX recipe_line_ingredient_idx ON recipe_line (ingredient_id);
