-- How many days a quote keeps its prices. Prices of small shops change often, so a week by default.
ALTER TABLE sale_setting
    ADD COLUMN quote_valid_days integer NOT NULL DEFAULT 7 CHECK (quote_valid_days BETWEEN 1 AND 90);

-- Quote numbers have their own count, apart from sales, and never repeat.
CREATE TABLE quote_counter (
    singleton   boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    last_number bigint  NOT NULL DEFAULT 0 CHECK (last_number >= 0)
);

INSERT INTO quote_counter DEFAULT VALUES;

-- A price offer that is not a receipt. "Expired" is never stored: it is an open quote past its date.
CREATE TABLE quote (
    id                     uuid        PRIMARY KEY,
    number                 bigint      NOT NULL UNIQUE CHECK (number > 0),
    branch_id              uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    customer_id            uuid        REFERENCES customer (id) ON DELETE RESTRICT,
    buyer_first_names      text        CHECK (char_length(buyer_first_names) <= 100),
    buyer_paternal_surname text        CHECK (char_length(buyer_paternal_surname) <= 100),
    buyer_maternal_surname text        CHECK (char_length(buyer_maternal_surname) <= 100),
    buyer_phone            text        CHECK (char_length(buyer_phone) <= 20),
    valid_until            date        NOT NULL,
    status                 text        NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CONVERTED', 'VOIDED')),
    sale_id                uuid        UNIQUE REFERENCES sale (id) ON DELETE RESTRICT,
    total_cents            bigint      NOT NULL CHECK (total_cents >= 0),
    created_by             uuid        NOT NULL,
    created_at             timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT quote_converted_has_sale CHECK ((status = 'CONVERTED') = (sale_id IS NOT NULL)),
    CONSTRAINT quote_customer_or_buyer CHECK (customer_id IS NULL OR (buyer_first_names IS NULL AND buyer_phone IS NULL))
);

CREATE INDEX quote_created_idx ON quote (created_at DESC);
CREATE INDEX quote_customer_idx ON quote (customer_id) WHERE customer_id IS NOT NULL;

-- Names are kept as they were offered, so the document reads the same if the product is renamed later.
CREATE TABLE quote_line (
    quote_id           uuid    NOT NULL REFERENCES quote (id) ON DELETE RESTRICT,
    position           integer NOT NULL CHECK (position >= 0),
    product_id         uuid    NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    variant_id         uuid    NOT NULL REFERENCES product_variant (id) ON DELETE RESTRICT,
    presentation_id    uuid    NOT NULL REFERENCES product_presentation (id) ON DELETE RESTRICT,
    product_name       text    NOT NULL CHECK (btrim(product_name) <> ''),
    variant_name       text    NOT NULL CHECK (btrim(variant_name) <> ''),
    presentation_name  text    NOT NULL CHECK (btrim(presentation_name) <> ''),
    quantity           bigint  NOT NULL CHECK (quantity > 0),
    normal_price_cents bigint  NOT NULL CHECK (normal_price_cents >= 0),
    unit_price_cents   bigint  NOT NULL CHECK (unit_price_cents >= 0),
    total_cents        bigint  NOT NULL CHECK (total_cents >= 0),
    price_source       text    NOT NULL CHECK (price_source IN ('NORMAL', 'QUANTITY', 'CUSTOMER_TYPE')),
    PRIMARY KEY (quote_id, position),
    CONSTRAINT quote_line_not_above_normal CHECK (unit_price_cents <= normal_price_cents)
);

-- The quote a sale came from. A quote turns into one sale only.
ALTER TABLE sale ADD COLUMN quote_id uuid REFERENCES quote (id) ON DELETE RESTRICT;

CREATE UNIQUE INDEX sale_quote_once ON sale (quote_id) WHERE quote_id IS NOT NULL;
