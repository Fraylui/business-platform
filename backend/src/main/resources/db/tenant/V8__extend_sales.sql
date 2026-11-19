-- Who attended each line, so commissions never require editing a closed sale.
ALTER TABLE sale_line ADD COLUMN attended_by uuid;

CREATE INDEX sale_line_attended_by_idx ON sale_line (attended_by) WHERE attended_by IS NOT NULL;

-- Each business chooses the payment method that comes selected at checkout.
ALTER TABLE sale_setting
    ADD COLUMN default_payment_method text NOT NULL DEFAULT 'CASH'
        CHECK (default_payment_method IN ('CASH', 'YAPE', 'PLIN', 'TRANSFER', 'CARD'));

-- A wallet payment counts as confirmed only when someone saw it arrive on the receiving phone.
ALTER TABLE sale_payment ADD COLUMN wallet_confirmed boolean NOT NULL DEFAULT true;

ALTER TABLE sale_payment
    ADD CONSTRAINT sale_payment_only_wallets_wait CHECK (wallet_confirmed OR method IN ('YAPE', 'PLIN'));

CREATE INDEX sale_payment_waiting_idx ON sale_payment (sale_id) WHERE NOT wallet_confirmed;

-- The later review of a wallet payment that could not be confirmed at the counter.
CREATE TABLE wallet_review (
    sale_id     uuid        PRIMARY KEY REFERENCES sale (id) ON DELETE RESTRICT,
    received    boolean     NOT NULL,
    note        text        CHECK (note IS NULL OR btrim(note) <> ''),
    reviewed_by uuid        NOT NULL,
    reviewed_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT wallet_review_missing_money_explained CHECK (received OR note IS NOT NULL)
);

CREATE TRIGGER wallet_review_no_row_change BEFORE UPDATE OR DELETE ON wallet_review
    FOR EACH ROW EXECUTE FUNCTION reject_ledger_change();
CREATE TRIGGER wallet_review_no_truncate BEFORE TRUNCATE ON wallet_review
    FOR EACH STATEMENT EXECUTE FUNCTION reject_ledger_change();
