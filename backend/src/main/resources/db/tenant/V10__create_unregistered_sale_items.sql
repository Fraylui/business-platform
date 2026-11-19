-- A line sold before its product was registered has no product, no stock and no known cost.
ALTER TABLE sale_line
    ALTER COLUMN product_id DROP NOT NULL,
    ALTER COLUMN variant_id DROP NOT NULL;

ALTER TABLE sale_line
    ADD CONSTRAINT sale_line_product_complete CHECK ((product_id IS NULL) = (variant_id IS NULL)),
    ADD CONSTRAINT sale_line_unregistered_is_simple CHECK (
        product_id IS NOT NULL
        OR (factor = 1000 AND quantity % 1000 = 0 AND base_quantity = quantity AND unit_price_cents = list_price_cents
            AND cost_cents = 0 AND shortage_quantity = 0 AND NOT prescription_verified)
    );

-- What still has to be registered as a product. Deciding is the only change ever made to a row.
CREATE TABLE unregistered_sale_item (
    sale_line_id  uuid        PRIMARY KEY REFERENCES sale_line (id) ON DELETE RESTRICT,
    branch_id     uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    created_at    timestamptz NOT NULL DEFAULT now(),
    outcome       text        CHECK (outcome IN ('REGISTERED', 'DISMISSED')),
    product_id    uuid        REFERENCES product (id) ON DELETE RESTRICT,
    resolved_at   timestamptz,
    resolved_by   uuid,
    CONSTRAINT unregistered_sale_item_resolution_complete CHECK (
        (outcome IS NULL) = (resolved_at IS NULL) AND (resolved_at IS NULL) = (resolved_by IS NULL)),
    CONSTRAINT unregistered_sale_item_product_when_registered CHECK ((outcome IS NOT DISTINCT FROM 'REGISTERED') = (product_id IS NOT NULL))
);

CREATE INDEX unregistered_sale_item_pending_idx ON unregistered_sale_item (branch_id, created_at DESC) WHERE outcome IS NULL;
CREATE INDEX unregistered_sale_item_product_idx ON unregistered_sale_item (product_id) WHERE product_id IS NOT NULL;

-- Owners always hold every permission, including the ones added later.
INSERT INTO role_permission (role_id, permission, scope)
SELECT id, 'SALES_MISC_ITEM', 'ALL' FROM role WHERE is_owner
ON CONFLICT DO NOTHING;
