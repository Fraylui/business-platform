-- Each part of a name lives in its own column. A person needs only first names, so the counter never stops to ask for more.
CREATE TABLE customer (
    id                 uuid        PRIMARY KEY DEFAULT uuidv7(),
    version            integer     NOT NULL DEFAULT 1 CHECK (version > 0),
    kind               text        NOT NULL CHECK (kind IN ('PERSON', 'COMPANY')),
    first_names        text        CHECK (btrim(first_names) <> '' AND length(first_names) <= 60),
    paternal_surname   text        CHECK (btrim(paternal_surname) <> '' AND length(paternal_surname) <= 40),
    maternal_surname   text        CHECK (btrim(maternal_surname) <> '' AND length(maternal_surname) <= 40),
    legal_name         text        CHECK (btrim(legal_name) <> '' AND length(legal_name) <= 120),
    trade_name         text        CHECK (btrim(trade_name) <> '' AND length(trade_name) <= 80),
    phone              text        CHECK (phone ~ '^9[0-9]{8}$'),
    document_type      text        CHECK (document_type IN ('DNI', 'RUC', 'CE')),
    document_number    text,
    note               text        CHECK (note IS NULL OR (btrim(note) <> '' AND length(note) <= 200)),
    credit_limit_cents bigint      CHECK (credit_limit_cents >= 0),
    created_by         uuid        NOT NULL,
    created_at         timestamptz NOT NULL DEFAULT now(),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    search_text        text GENERATED ALWAYS AS (
        regexp_replace(
            translate(
                lower(coalesce(first_names, '') || ' ' || coalesce(paternal_surname, '') || ' ' || coalesce(maternal_surname, '') || ' '
                      || coalesce(legal_name, '') || ' ' || coalesce(trade_name, '') || ' ' || coalesce(phone, '') || ' '
                      || coalesce(document_number, '')),
                'áàäâéèëêíìïîóòöôúùüûñ',
                'aaaaeeeeiiiioooouuuun'),
            '\s+', ' ', 'g')
    ) STORED,
    CONSTRAINT customer_person_names CHECK (
        kind <> 'PERSON' OR (first_names IS NOT NULL AND legal_name IS NULL AND trade_name IS NULL)),
    CONSTRAINT customer_company_names CHECK (
        kind <> 'COMPANY' OR (legal_name IS NOT NULL AND first_names IS NULL AND paternal_surname IS NULL AND maternal_surname IS NULL)),
    CONSTRAINT customer_document_complete CHECK ((document_type IS NULL) = (document_number IS NULL)),
    CONSTRAINT customer_document_shape CHECK (
        document_type IS NULL
        OR (document_type = 'DNI' AND document_number ~ '^[0-9]{8}$')
        OR (document_type = 'RUC' AND document_number ~ '^(10|15|17|20)[0-9]{9}$')
        OR (document_type = 'CE' AND document_number ~ '^[A-Z0-9]{8,12}$'))
);

CREATE UNIQUE INDEX customer_document_idx ON customer (document_type, document_number) WHERE document_number IS NOT NULL;
CREATE INDEX customer_order_idx ON customer (lower(coalesce(first_names, legal_name)), lower(coalesce(paternal_surname, '')));

-- Every credit sale adds and every payment subtracts. The balance is always the sum, so nothing here is ever edited.
CREATE TABLE customer_credit_movement (
    id           uuid        PRIMARY KEY DEFAULT uuidv7(),
    customer_id  uuid        NOT NULL REFERENCES customer (id) ON DELETE RESTRICT,
    type         text        NOT NULL CHECK (type IN ('CHARGE', 'PAYMENT')),
    amount_cents bigint      NOT NULL CHECK (amount_cents > 0),
    sale_id      uuid        REFERENCES sale (id) ON DELETE RESTRICT,
    branch_id    uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    method       text        CHECK (method IN ('CASH', 'YAPE', 'PLIN', 'TRANSFER', 'CARD')),
    note         text        CHECK (note IS NULL OR btrim(note) <> ''),
    recorded_by  uuid        NOT NULL,
    recorded_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT customer_credit_charge_has_sale CHECK ((type = 'CHARGE') = (sale_id IS NOT NULL)),
    CONSTRAINT customer_credit_payment_has_method CHECK ((type = 'PAYMENT') = (method IS NOT NULL))
);

CREATE INDEX customer_credit_movement_customer_idx ON customer_credit_movement (customer_id, recorded_at, id);
CREATE INDEX customer_credit_movement_sale_idx ON customer_credit_movement (sale_id) WHERE sale_id IS NOT NULL;
CREATE INDEX customer_credit_movement_branch_day_idx ON customer_credit_movement (branch_id, recorded_at);

CREATE TRIGGER customer_credit_movement_no_row_change BEFORE UPDATE OR DELETE ON customer_credit_movement
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER customer_credit_movement_no_truncate BEFORE TRUNCATE ON customer_credit_movement
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
