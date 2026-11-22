-- Who the business is for the tax office. The regime is part of internal control too, so it exists without the paid extra.
CREATE TABLE tax_profile (
    singleton         boolean     PRIMARY KEY DEFAULT true CHECK (singleton),
    regime            text        NOT NULL DEFAULT 'NONE' CHECK (regime IN ('NONE', 'NRUS', 'RER', 'RMT', 'GENERAL')),
    ruc               text        CHECK (ruc ~ '^(10|15|16|17|20)[0-9]{9}$'),
    legal_name        text        CHECK (length(btrim(legal_name)) BETWEEN 1 AND 200),
    trade_name        text        CHECK (length(trade_name) <= 200),
    address           text        CHECK (length(btrim(address)) BETWEEN 1 AND 200),
    ubigeo            text        CHECK (ubigeo ~ '^[0-9]{6}$'),
    -- What the counter issues unless the cashier picks something else.
    default_document  text        NOT NULL DEFAULT 'TICKET' CHECK (default_document IN ('TICKET', 'RECEIPT', 'ASK')),
    -- GENERAL is 18 %; MYPE_REDUCED is the rate the law gives small restaurants and hotels, which changes by year.
    igv_plan          text        NOT NULL DEFAULT 'GENERAL' CHECK (igv_plan IN ('GENERAL', 'MYPE_REDUCED')),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT tax_profile_ruc_needs_regime CHECK (regime <> 'NONE' OR ruc IS NULL)
);

INSERT INTO tax_profile DEFAULT VALUES;

-- How the platform reaches the tax office for this business. Secrets are sealed and never leave the server.
CREATE TABLE einvoice_credential (
    singleton            boolean     PRIMARY KEY DEFAULT true CHECK (singleton),
    environment          text        NOT NULL DEFAULT 'TEST' CHECK (environment IN ('TEST', 'PRODUCTION')),
    sol_user             text        CHECK (sol_user ~ '^[A-Z0-9]{3,20}$'),
    sol_password_sealed  bytea,
    certificate_sealed   bytea,
    certificate_password_sealed bytea,
    certificate_subject  text,
    certificate_valid_until date,
    tested_at            timestamptz,
    -- The last day the daily review ran, so its notices reach the owner at most once a day.
    watched_on           date,
    updated_by           uuid,
    updated_at           timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT einvoice_certificate_whole CHECK (
        (certificate_sealed IS NULL) = (certificate_password_sealed IS NULL)
        AND (certificate_sealed IS NULL) = (certificate_valid_until IS NULL)),
    CONSTRAINT einvoice_sol_whole CHECK ((sol_user IS NULL) = (sol_password_sealed IS NULL))
);

INSERT INTO einvoice_credential DEFAULT VALUES;

-- One counter per series, so numbers never skip or repeat even with two counters selling at once.
CREATE TABLE einvoice_series (
    id          uuid    PRIMARY KEY DEFAULT uuidv7(),
    branch_id   uuid    NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    kind        text    NOT NULL CHECK (kind IN ('INVOICE', 'RECEIPT', 'CREDIT_NOTE')),
    series      text    NOT NULL CHECK (series ~ '^[BF][A-Z0-9]{3}$'),
    last_number bigint  NOT NULL DEFAULT 0 CHECK (last_number BETWEEN 0 AND 99999999),
    CONSTRAINT einvoice_series_unique UNIQUE (series),
    CONSTRAINT einvoice_series_letter CHECK (
        (kind = 'INVOICE' AND series LIKE 'F%') OR (kind = 'RECEIPT' AND series LIKE 'B%') OR kind = 'CREDIT_NOTE')
);

CREATE INDEX einvoice_series_branch_idx ON einvoice_series (branch_id, kind);

-- Groups sent together: the daily summary of receipts (RC) and a voiding notice (RA).
CREATE TABLE einvoice_batch (
    id           uuid        PRIMARY KEY DEFAULT uuidv7(),
    kind         text        NOT NULL CHECK (kind IN ('SUMMARY', 'VOIDING')),
    -- The day the documents were issued, and the day the summary was generated: its name counts within the latter.
    documents_day date       NOT NULL,
    generated_on date        NOT NULL,
    sequence     integer     NOT NULL CHECK (sequence BETWEEN 1 AND 99999),
    status       text        NOT NULL DEFAULT 'SIGNED' CHECK (status IN ('SIGNED', 'SENT', 'ACCEPTED', 'REJECTED')),
    ticket       text        CHECK (length(ticket) <= 40),
    signed_xml   bytea       NOT NULL,
    response_code text,
    response_note text       CHECK (length(response_note) <= 1000),
    cdr          bytea,
    attempts     integer     NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    created_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT einvoice_batch_sequence UNIQUE (kind, generated_on, sequence)
);

CREATE INDEX einvoice_batch_due_idx ON einvoice_batch (next_attempt_at) WHERE status IN ('SIGNED', 'SENT');

-- A receipt is never deleted or rewritten: it is voided, or corrected with a credit note.
CREATE TABLE einvoice_receipt (
    id               uuid        PRIMARY KEY DEFAULT uuidv7(),
    kind             text        NOT NULL CHECK (kind IN ('INVOICE', 'RECEIPT', 'CREDIT_NOTE')),
    series           text        NOT NULL REFERENCES einvoice_series (series) ON DELETE RESTRICT,
    number           bigint      NOT NULL CHECK (number BETWEEN 1 AND 99999999),
    source_type      text        NOT NULL CHECK (source_type IN ('SALE', 'RETURN')),
    source_id        uuid        NOT NULL,
    branch_id        uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    corrects_id      uuid        REFERENCES einvoice_receipt (id) ON DELETE RESTRICT,
    issued_at        timestamptz NOT NULL,
    issue_day        date        NOT NULL,
    buyer_doc_type   text        NOT NULL CHECK (buyer_doc_type IN ('0', '1', '4', '6', '7')),
    buyer_doc_number text        NOT NULL CHECK (length(buyer_doc_number) BETWEEN 1 AND 15),
    buyer_name       text        NOT NULL CHECK (length(btrim(buyer_name)) BETWEEN 1 AND 200),
    taxed_cents      bigint      NOT NULL CHECK (taxed_cents >= 0),
    exempt_cents     bigint      NOT NULL CHECK (exempt_cents >= 0),
    unaffected_cents bigint      NOT NULL CHECK (unaffected_cents >= 0),
    tax_cents        bigint      NOT NULL CHECK (tax_cents >= 0),
    -- The plastic bag tax (ICBPER) is not part of the IGV base: it is added on top.
    bag_tax_cents    bigint      NOT NULL DEFAULT 0 CHECK (bag_tax_cents >= 0),
    tax_rate_bp      integer     CHECK (tax_rate_bp BETWEEN 1 AND 10000),
    payable_cents    bigint      NOT NULL CHECK (payable_cents >= 0),
    digest           text        NOT NULL CHECK (length(digest) BETWEEN 20 AND 100),
    signed_xml       bytea       NOT NULL,
    status           text        NOT NULL DEFAULT 'SIGNED'
                                 CHECK (status IN ('SIGNED', 'IN_SUMMARY', 'ACCEPTED', 'OBSERVED', 'REJECTED', 'VOID_REQUESTED', 'VOIDED')),
    batch_id         uuid        REFERENCES einvoice_batch (id) ON DELETE RESTRICT,
    void_batch_id    uuid        REFERENCES einvoice_batch (id) ON DELETE RESTRICT,
    response_code    text,
    response_note    text        CHECK (length(response_note) <= 1000),
    cdr              bytea,
    attempts         integer     NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at  timestamptz NOT NULL DEFAULT now(),
    issued_by        uuid        NOT NULL,
    CONSTRAINT einvoice_receipt_number UNIQUE (series, number),
    CONSTRAINT einvoice_receipt_once UNIQUE (source_type, source_id, kind),
    CONSTRAINT einvoice_receipt_adds_up CHECK (payable_cents = taxed_cents + exempt_cents + unaffected_cents + tax_cents + bag_tax_cents),
    CONSTRAINT einvoice_receipt_note_corrects CHECK ((kind = 'CREDIT_NOTE') = (corrects_id IS NOT NULL)),
    CONSTRAINT einvoice_invoice_needs_ruc CHECK (kind <> 'INVOICE' OR buyer_doc_type = '6')
);

CREATE INDEX einvoice_receipt_due_idx ON einvoice_receipt (next_attempt_at) WHERE status = 'SIGNED';
CREATE INDEX einvoice_receipt_branch_day_idx ON einvoice_receipt (branch_id, issue_day DESC);
CREATE INDEX einvoice_receipt_source_idx ON einvoice_receipt (source_id);
CREATE INDEX einvoice_receipt_batch_idx ON einvoice_receipt (batch_id) WHERE batch_id IS NOT NULL;

-- What was signed is what the tax office has: the document never changes once written, and statuses only move forward.
CREATE FUNCTION einvoice_receipt_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.signed_xml IS DISTINCT FROM OLD.signed_xml OR NEW.digest IS DISTINCT FROM OLD.digest
       OR NEW.series IS DISTINCT FROM OLD.series OR NEW.number IS DISTINCT FROM OLD.number
       OR NEW.payable_cents IS DISTINCT FROM OLD.payable_cents OR NEW.kind IS DISTINCT FROM OLD.kind THEN
        RAISE EXCEPTION 'An issued electronic receipt cannot be rewritten' USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.status <> OLD.status AND NOT (
        (OLD.status = 'SIGNED' AND NEW.status IN ('IN_SUMMARY', 'ACCEPTED', 'OBSERVED', 'REJECTED'))
        OR (OLD.status = 'IN_SUMMARY' AND NEW.status IN ('SIGNED', 'ACCEPTED', 'OBSERVED', 'REJECTED'))
        OR (OLD.status IN ('ACCEPTED', 'OBSERVED') AND NEW.status = 'VOID_REQUESTED')
        OR (OLD.status = 'VOID_REQUESTED' AND NEW.status IN ('VOIDED', 'ACCEPTED', 'OBSERVED'))) THEN
        RAISE EXCEPTION 'An electronic receipt cannot go from % to %', OLD.status, NEW.status USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER einvoice_receipt_guard BEFORE UPDATE ON einvoice_receipt FOR EACH ROW EXECUTE FUNCTION einvoice_receipt_guard();

CREATE FUNCTION einvoice_receipt_no_delete() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'An electronic receipt is voided, never deleted' USING ERRCODE = 'check_violation';
END;
$$;

CREATE TRIGGER einvoice_receipt_no_delete BEFORE DELETE ON einvoice_receipt FOR EACH ROW EXECUTE FUNCTION einvoice_receipt_no_delete();

-- How each product is taxed and measured for the tax office. Most goods are taxed at the standard rate.
ALTER TABLE product
    ADD COLUMN tax_treatment text NOT NULL DEFAULT 'TAXED' CHECK (tax_treatment IN ('TAXED', 'EXEMPT', 'UNAFFECTED')),
    ADD COLUMN tax_rate_bp integer CHECK (tax_rate_bp BETWEEN 0 AND 10000),
    ADD COLUMN sunat_unit text CHECK (sunat_unit ~ '^[A-Z0-9]{2,3}$'),
    ADD COLUMN plastic_bag boolean NOT NULL DEFAULT false;

COMMENT ON COLUMN product.tax_rate_bp IS 'Empty means the business standard rate (18 %); set only for reduced rates such as MYPE restaurants.';
