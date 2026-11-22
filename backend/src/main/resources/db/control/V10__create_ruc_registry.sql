-- SUNAT's reduced RUC registry, active taxpayers only, reloaded every week. It is public data and can always be
-- downloaded again, so the table is unlogged: fast to load, and after a crash it is simply loaded once more.
CREATE UNLOGGED TABLE ruc_registry (
    ruc      text PRIMARY KEY CHECK (ruc ~ '^[0-9]{11}$'),
    name     text NOT NULL,
    domicile text,
    ubigeo   text,
    address  text
);

-- When the registry was last loaded, from which file, and how many taxpayers it holds.
CREATE TABLE ruc_registry_state (
    singleton   boolean     PRIMARY KEY DEFAULT true CHECK (singleton),
    loaded_at   timestamptz,
    source_date timestamptz,
    taxpayers   bigint      NOT NULL DEFAULT 0 CHECK (taxpayers >= 0)
);

INSERT INTO ruc_registry_state DEFAULT VALUES;
