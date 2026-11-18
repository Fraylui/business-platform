-- The abilities this business uses. Its category only sets the starting point.
CREATE TABLE business_capability (
    capability text        PRIMARY KEY CHECK (capability ~ '^[A-Z_]+$'),
    enabled_at timestamptz NOT NULL DEFAULT now()
);
