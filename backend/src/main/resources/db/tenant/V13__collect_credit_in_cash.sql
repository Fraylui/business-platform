-- A payment of a debt enters the register like a sale, linked to the customer's account.
ALTER TABLE cash_movement
    ADD COLUMN credit_movement_id uuid REFERENCES customer_credit_movement (id) ON DELETE RESTRICT;

ALTER TABLE cash_movement
    DROP CONSTRAINT cash_movement_type_check,
    DROP CONSTRAINT cash_movement_manual_rules;

ALTER TABLE cash_movement
    ADD CONSTRAINT cash_movement_type_check CHECK (type IN ('SALE', 'COLLECTION', 'CASH_IN', 'CASH_OUT', 'FLOAT', 'EXPENSE')),
    ADD CONSTRAINT cash_movement_collection_matches CHECK ((type = 'COLLECTION') = (credit_movement_id IS NOT NULL)),
    ADD CONSTRAINT cash_movement_collection_positive CHECK (type <> 'COLLECTION' OR amount_cents > 0),
    ADD CONSTRAINT cash_movement_manual_rules CHECK (
        type IN ('SALE', 'COLLECTION')
        OR (method = 'CASH' AND amount_cents > 0 AND (
            (type IN ('CASH_IN', 'CASH_OUT') AND session_id IS NOT NULL AND note IS NOT NULL)
            OR (type = 'EXPENSE' AND session_id IS NULL AND note IS NOT NULL)
            OR (type = 'FLOAT' AND session_id IS NULL)
        ))
    );

CREATE UNIQUE INDEX cash_movement_credit_idx ON cash_movement (credit_movement_id) WHERE credit_movement_id IS NOT NULL;
