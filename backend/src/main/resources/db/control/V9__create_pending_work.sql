-- Businesses with work that cannot wait for someone to open them, such as receipts the tax office must get before a
-- deadline. Background jobs read this short list instead of waking every business.
CREATE TABLE pending_work (
    tenant_id  uuid        NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    kind       text        NOT NULL CHECK (kind ~ '^[a-z][a-z0-9_.-]{1,40}$'),
    since      timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, kind)
);
