-- Everything a person may type to find a product at the counter, without accents or capital letters.
ALTER TABLE product
    ADD COLUMN sale_search_text text GENERATED ALWAYS AS (
        regexp_replace(
            translate(
                lower(name || ' ' || coalesce(brand, '') || ' ' || coalesce(compatibility, '')),
                'áàäâéèëêíìïîóòöôúùüûñ',
                'aaaaeeeeiiiioooouuuun'),
            '\s+', ' ', 'g')
    ) STORED;

-- What the owner suggests selling when a product cannot be sold.
CREATE TABLE product_alternative (
    product_id     uuid    NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    alternative_id uuid    NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    position       integer NOT NULL CHECK (position >= 0),
    PRIMARY KEY (product_id, alternative_id),
    CONSTRAINT product_alternative_not_itself CHECK (product_id <> alternative_id)
);

CREATE INDEX product_alternative_target_idx ON product_alternative (alternative_id);
