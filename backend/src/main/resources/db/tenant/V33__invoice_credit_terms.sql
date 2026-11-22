-- An invoice for a sale left partly on credit says so: the pending amount and the day it is due (SUNAT, since 2021).
ALTER TABLE tax_profile
    ADD COLUMN credit_days integer NOT NULL DEFAULT 15 CHECK (credit_days BETWEEN 1 AND 365);

ALTER TABLE einvoice_receipt
    ADD COLUMN credit_cents bigint CHECK (credit_cents > 0),
    ADD COLUMN credit_due   date,
    ADD CONSTRAINT einvoice_credit_whole CHECK ((credit_cents IS NULL) = (credit_due IS NULL)),
    ADD CONSTRAINT einvoice_credit_within_total CHECK (credit_cents IS NULL OR credit_cents <= payable_cents),
    ADD CONSTRAINT einvoice_credit_after_issue CHECK (credit_due IS NULL OR credit_due > issue_day);
