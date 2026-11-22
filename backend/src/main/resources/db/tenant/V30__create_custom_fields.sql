-- Data a business adds to its products and customers, such as a season or a birthday.
CREATE TABLE custom_field (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    entity     text        NOT NULL CHECK (entity IN ('PRODUCT', 'CUSTOMER')),
    label      text        NOT NULL CHECK (btrim(label) <> '' AND length(label) <= 40),
    type       text        NOT NULL CHECK (type IN ('TEXT', 'NUMBER', 'DATE', 'CHOICE', 'YES_NO')),
    options    text[]      NOT NULL DEFAULT '{}' CHECK (cardinality(options) <= 30),
    required   boolean     NOT NULL DEFAULT false,
    position   integer     NOT NULL DEFAULT 0,
    archived   boolean     NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX custom_field_label_idx ON custom_field (entity, lower(label)) WHERE NOT archived;

-- One value per field and record. The value is text in a shape its type checks: "12.5", "2026-11-21", "true".
CREATE TABLE custom_value (
    field_id  uuid NOT NULL REFERENCES custom_field (id) ON DELETE CASCADE,
    entity_id uuid NOT NULL,
    value     text NOT NULL CHECK (length(value) <= 200),
    PRIMARY KEY (field_id, entity_id)
);

CREATE INDEX custom_value_entity_idx ON custom_value (entity_id);
