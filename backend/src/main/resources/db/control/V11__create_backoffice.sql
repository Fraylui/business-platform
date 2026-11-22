-- The internal panel: who runs the platform, what each business pays and whether it is held for not paying.

-- A hold keeps a business's data and its database up to date, but its team cannot work until it is released.
-- It is separate from status, which is about the database itself.
ALTER TABLE tenant
    ADD COLUMN held_at     timestamptz,
    ADD COLUMN hold_reason text CHECK (hold_reason IS NULL OR (btrim(hold_reason) <> '' AND length(hold_reason) <= 200)),
    ADD CONSTRAINT tenant_hold_has_reason CHECK ((held_at IS NULL) = (hold_reason IS NULL));

-- People who run the platform. Added only at start from configuration, never from the web.
CREATE TABLE platform_operator (
    person_id uuid        PRIMARY KEY REFERENCES person (id) ON DELETE RESTRICT,
    added_at  timestamptz NOT NULL DEFAULT now()
);

-- One row: the platform's own settings, editable from the panel.
CREATE TABLE platform_setting (
    id                   boolean     PRIMARY KEY DEFAULT true CHECK (id),
    trial_days           integer     NOT NULL DEFAULT 15 CHECK (trial_days BETWEEN 0 AND 90),
    grace_days           integer     NOT NULL DEFAULT 7 CHECK (grace_days BETWEEN 0 AND 60),
    default_price_cents  bigint      NOT NULL DEFAULT 4900 CHECK (default_price_cents BETWEEN 0 AND 10000000),
    payment_instructions text        NOT NULL DEFAULT 'Escríbenos para coordinar tu pago.'
                                     CHECK (btrim(payment_instructions) <> '' AND length(payment_instructions) <= 400),
    updated_at           timestamptz NOT NULL DEFAULT now()
);
INSERT INTO platform_setting DEFAULT VALUES;

-- What a business pays. Created with the business's first look in the panel or its first payment.
CREATE TABLE subscription (
    tenant_id   uuid        PRIMARY KEY REFERENCES tenant (id) ON DELETE CASCADE,
    price_cents bigint      CHECK (price_cents IS NULL OR price_cents BETWEEN 0 AND 10000000),
    paid_until  date,
    note        text        CHECK (note IS NULL OR (btrim(note) <> '' AND length(note) <= 400)),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
COMMENT ON COLUMN subscription.price_cents IS 'Empty means the platform default price.';

-- Payments are never changed: a mistake is fixed with another entry.
CREATE TABLE subscription_payment (
    id           uuid        PRIMARY KEY DEFAULT uuidv7(),
    tenant_id    uuid        NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    amount_cents bigint      NOT NULL CHECK (amount_cents BETWEEN 1 AND 100000000),
    method       text        NOT NULL CHECK (method IN ('YAPE', 'PLIN', 'TRANSFER', 'CASH')),
    paid_on      date        NOT NULL,
    covers_until date        NOT NULL,
    reference    text        CHECK (reference IS NULL OR (btrim(reference) <> '' AND length(reference) <= 60)),
    recorded_by  uuid        NOT NULL REFERENCES person (id) ON DELETE RESTRICT,
    recorded_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT subscription_payment_covers_after_paid CHECK (covers_until >= paid_on)
);
CREATE INDEX subscription_payment_tenant_idx ON subscription_payment (tenant_id, paid_on DESC);
CREATE INDEX subscription_payment_day_idx ON subscription_payment (paid_on);

CREATE FUNCTION reject_payment_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'subscription payments are never changed';
END;
$$;
CREATE TRIGGER subscription_payment_no_change BEFORE UPDATE OR DELETE ON subscription_payment
    FOR EACH ROW WHEN (pg_trigger_depth() = 0) EXECUTE FUNCTION reject_payment_change();
