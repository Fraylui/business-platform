-- How many branches the business has contracted. One comes with every business; the platform sets more from the panel.
CREATE TABLE business_capacity (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    branches  integer NOT NULL DEFAULT 1 CHECK (branches BETWEEN 1 AND 50)
);

-- A business that already has more branches keeps them all.
INSERT INTO business_capacity (branches) SELECT greatest(1, least(50, count(*))) FROM branch;
