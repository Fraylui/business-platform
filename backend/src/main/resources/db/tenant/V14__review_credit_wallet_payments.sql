-- A Yape or Plin payment counts as confirmed only when someone saw it arrive on the business phone.
-- When it never arrived, a reversal puts the debt back. Nothing already recorded is edited.
ALTER TABLE customer_credit_movement
    ADD COLUMN wallet_confirmed boolean NOT NULL DEFAULT true,
    ADD COLUMN reverses_id uuid REFERENCES customer_credit_movement (id) ON DELETE RESTRICT;

ALTER TABLE customer_credit_movement DROP CONSTRAINT customer_credit_movement_type_check;

ALTER TABLE customer_credit_movement
    ADD CONSTRAINT customer_credit_movement_type_check CHECK (type IN ('CHARGE', 'PAYMENT', 'REVERSAL')),
    ADD CONSTRAINT customer_credit_reversal_has_target CHECK ((type = 'REVERSAL') = (reverses_id IS NOT NULL)),
    ADD CONSTRAINT customer_credit_only_wallets_wait CHECK (wallet_confirmed OR (type = 'PAYMENT' AND method IN ('YAPE', 'PLIN')));

CREATE UNIQUE INDEX customer_credit_reversal_idx ON customer_credit_movement (reverses_id) WHERE reverses_id IS NOT NULL;
CREATE INDEX customer_credit_waiting_idx ON customer_credit_movement (branch_id, recorded_at) WHERE NOT wallet_confirmed;

CREATE TABLE credit_wallet_review (
    movement_id uuid        PRIMARY KEY REFERENCES customer_credit_movement (id) ON DELETE RESTRICT,
    received    boolean     NOT NULL,
    note        text        CHECK (note IS NULL OR btrim(note) <> ''),
    reviewed_by uuid        NOT NULL,
    reviewed_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT credit_wallet_review_missing_money_explained CHECK (received OR note IS NOT NULL)
);

CREATE TRIGGER credit_wallet_review_no_row_change BEFORE UPDATE OR DELETE ON credit_wallet_review
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER credit_wallet_review_no_truncate BEFORE TRUNCATE ON credit_wallet_review
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
