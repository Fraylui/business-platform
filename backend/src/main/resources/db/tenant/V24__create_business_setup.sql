-- What the owner already told the quick-start list: that they work alone, that the register mode suits them, or to hide it.
CREATE TABLE business_setup (
    singleton      boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    works_alone    boolean NOT NULL DEFAULT false,
    cash_confirmed boolean NOT NULL DEFAULT false,
    dismissed      boolean NOT NULL DEFAULT false
);

INSERT INTO business_setup DEFAULT VALUES;
