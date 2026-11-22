-- Where to deliver or invoice, kept apart like every other part of a customer.
ALTER TABLE customer
    ADD COLUMN address text CHECK (address IS NULL OR (btrim(address) <> '' AND length(address) <= 200));

-- Which customer data this business asks for, and when. The law adds its own on top (an invoice needs a RUC).
CREATE TABLE customer_requirement (
    singleton  boolean     PRIMARY KEY DEFAULT true CHECK (singleton),
    phone      text        NOT NULL DEFAULT 'NEVER' CHECK (phone IN ('NEVER', 'ON_CREDIT', 'ON_INVOICE', 'ALWAYS')),
    document   text        NOT NULL DEFAULT 'NEVER' CHECK (document IN ('NEVER', 'ON_CREDIT', 'ON_INVOICE', 'ALWAYS')),
    address    text        NOT NULL DEFAULT 'NEVER' CHECK (address IN ('NEVER', 'ON_CREDIT', 'ON_INVOICE', 'ALWAYS')),
    updated_by uuid,
    updated_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO customer_requirement DEFAULT VALUES;
