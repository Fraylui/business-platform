-- Each part of a name lives in its own column. A person needs only first names; a company, its legal name.
CREATE TABLE supplier (
    id               uuid        PRIMARY KEY DEFAULT uuidv7(),
    version          integer     NOT NULL DEFAULT 1 CHECK (version > 0),
    kind             text        NOT NULL CHECK (kind IN ('PERSON', 'COMPANY')),
    first_names      text        CHECK (btrim(first_names) <> '' AND length(first_names) <= 60),
    paternal_surname text        CHECK (btrim(paternal_surname) <> '' AND length(paternal_surname) <= 40),
    maternal_surname text        CHECK (btrim(maternal_surname) <> '' AND length(maternal_surname) <= 40),
    legal_name       text        CHECK (btrim(legal_name) <> '' AND length(legal_name) <= 120),
    trade_name       text        CHECK (btrim(trade_name) <> '' AND length(trade_name) <= 80),
    phone            text        CHECK (phone ~ '^9[0-9]{8}$'),
    document_type    text        CHECK (document_type IN ('DNI', 'RUC', 'CE')),
    document_number  text,
    credit_days      integer     CHECK (credit_days BETWEEN 0 AND 365),
    note             text        CHECK (note IS NULL OR (btrim(note) <> '' AND length(note) <= 200)),
    created_by       uuid        NOT NULL,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    search_text      text GENERATED ALWAYS AS (
        regexp_replace(
            translate(
                lower(coalesce(first_names, '') || ' ' || coalesce(paternal_surname, '') || ' ' || coalesce(maternal_surname, '') || ' '
                      || coalesce(legal_name, '') || ' ' || coalesce(trade_name, '') || ' ' || coalesce(phone, '') || ' '
                      || coalesce(document_number, '')),
                'áàäâéèëêíìïîóòöôúùüûñ',
                'aaaaeeeeiiiioooouuuun'),
            '\s+', ' ', 'g')
    ) STORED,
    CONSTRAINT supplier_person_names CHECK (
        kind <> 'PERSON' OR (first_names IS NOT NULL AND legal_name IS NULL AND trade_name IS NULL)),
    CONSTRAINT supplier_company_names CHECK (
        kind <> 'COMPANY' OR (legal_name IS NOT NULL AND first_names IS NULL AND paternal_surname IS NULL AND maternal_surname IS NULL)),
    CONSTRAINT supplier_document_complete CHECK ((document_type IS NULL) = (document_number IS NULL)),
    CONSTRAINT supplier_document_shape CHECK (
        document_type IS NULL
        OR (document_type = 'DNI' AND document_number ~ '^[0-9]{8}$')
        OR (document_type = 'RUC' AND document_number ~ '^(10|15|17|20)[0-9]{9}$')
        OR (document_type = 'CE' AND document_number ~ '^[A-Z0-9]{8,12}$'))
);

CREATE UNIQUE INDEX supplier_document_idx ON supplier (document_type, document_number) WHERE document_number IS NOT NULL;
