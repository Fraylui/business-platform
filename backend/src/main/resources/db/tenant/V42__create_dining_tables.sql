-- The tables of each branch, in the order the business lays them out. A removed table stays, inactive, so old
-- orders still name it.
CREATE TABLE dining_table (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    branch_id  uuid        NOT NULL REFERENCES branch (id),
    name       text        NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 30),
    position   integer     NOT NULL CHECK (position >= 0),
    active     boolean     NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX dining_table_name_idx ON dining_table (branch_id, lower(name)) WHERE active;
CREATE INDEX dining_table_branch_idx ON dining_table (branch_id, position);
