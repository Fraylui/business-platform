-- Loop 21: lower prices for those who buy more or for the kind of customer they are.

-- From so many whole units of a presentation on one line, each unit costs less. Up to three per presentation.
CREATE TABLE presentation_price_tier (
    presentation_id uuid   NOT NULL REFERENCES product_presentation (id) ON DELETE CASCADE,
    min_quantity    bigint NOT NULL CHECK (min_quantity > 1),
    price_cents     bigint NOT NULL CHECK (price_cents >= 0),
    PRIMARY KEY (presentation_id, min_quantity)
);

-- Kinds of customer the business names itself, such as "Maestro de obra".
CREATE TABLE customer_type (
    id          uuid        PRIMARY KEY DEFAULT uuidv7(),
    name        text        NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 40),
    percent_off integer     NOT NULL DEFAULT 0 CHECK (percent_off BETWEEN 0 AND 50),
    created_at  timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX customer_type_name_idx ON customer_type (lower(name));

-- A lower price a kind of customer pays for one presentation.
CREATE TABLE customer_type_price (
    customer_type_id uuid   NOT NULL REFERENCES customer_type (id) ON DELETE CASCADE,
    presentation_id  uuid   NOT NULL REFERENCES product_presentation (id) ON DELETE CASCADE,
    price_cents      bigint NOT NULL CHECK (price_cents >= 0),
    PRIMARY KEY (customer_type_id, presentation_id)
);

CREATE INDEX customer_type_price_presentation_idx ON customer_type_price (presentation_id);

ALTER TABLE customer ADD COLUMN customer_type_id uuid REFERENCES customer_type (id) ON DELETE SET NULL;
CREATE INDEX customer_type_idx ON customer (customer_type_id) WHERE customer_type_id IS NOT NULL;

-- Who the sale was for, when the cashier chose someone.
ALTER TABLE sale ADD COLUMN customer_id uuid REFERENCES customer (id) ON DELETE RESTRICT;
CREATE INDEX sale_customer_idx ON sale (customer_id) WHERE customer_id IS NOT NULL;

-- The normal price next to the price the line started from, and why it dropped.
ALTER TABLE sale_line
    ADD COLUMN normal_price_cents bigint CHECK (normal_price_cents >= 0),
    ADD COLUMN price_source text NOT NULL DEFAULT 'NORMAL' CHECK (price_source IN ('NORMAL', 'QUANTITY', 'CUSTOMER_TYPE', 'QUOTE')),
    ADD CONSTRAINT sale_line_wholesale_not_above_normal CHECK (normal_price_cents IS NULL OR list_price_cents <= normal_price_cents);

-- Every wholesale price that was ever offered, so a sale made without internet can prove the price it saw.
-- A row without presentation keeps a customer type's percentage off in price_cents.
CREATE TABLE wholesale_price_change (
    id               uuid        PRIMARY KEY DEFAULT uuidv7(),
    product_id       uuid        REFERENCES product (id) ON DELETE RESTRICT,
    presentation_id  uuid,
    customer_type_id uuid,
    min_quantity     bigint,
    price_cents      bigint      NOT NULL CHECK (price_cents >= 0),
    actor_id         uuid        NOT NULL,
    changed_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT wholesale_price_change_target CHECK (
        (presentation_id IS NOT NULL AND product_id IS NOT NULL)
        OR (presentation_id IS NULL AND customer_type_id IS NOT NULL AND price_cents <= 50)
    )
);

CREATE INDEX wholesale_price_change_presentation_idx ON wholesale_price_change (presentation_id, changed_at DESC);
CREATE INDEX wholesale_price_change_type_idx ON wholesale_price_change (customer_type_id, changed_at DESC) WHERE presentation_id IS NULL;

CREATE TRIGGER wholesale_price_change_no_row_change
    BEFORE UPDATE OR DELETE ON wholesale_price_change
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();

CREATE TRIGGER wholesale_price_change_no_truncate
    BEFORE TRUNCATE ON wholesale_price_change
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();

-- Businesses created before this version get the new permissions in their starting roles.
INSERT INTO role_permission (role_id, permission, scope)
SELECT r.id, p.permission, p.scope
FROM role r
JOIN (VALUES ('OWNER', 'PRICES_WHOLESALE_MANAGE', 'ALL'), ('OWNER', 'QUOTES_CREATE', 'ALL'),
             ('ADMINISTRATOR', 'PRICES_WHOLESALE_MANAGE', 'ALL'), ('ADMINISTRATOR', 'QUOTES_CREATE', 'ALL'),
             ('MANAGER', 'QUOTES_CREATE', 'BRANCH'), ('CASHIER', 'QUOTES_CREATE', 'BRANCH')) AS p (template, permission, scope)
  ON r.template_code = p.template
ON CONFLICT DO NOTHING;
