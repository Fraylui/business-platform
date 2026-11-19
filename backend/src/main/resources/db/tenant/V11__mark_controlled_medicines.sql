-- A controlled medicine always needs a prescription, and its sale stays blocked until its control is defined.
ALTER TABLE product
    ADD COLUMN controlled boolean NOT NULL DEFAULT false,
    ADD CONSTRAINT product_controlled_needs_prescription CHECK (NOT controlled OR requires_prescription);
