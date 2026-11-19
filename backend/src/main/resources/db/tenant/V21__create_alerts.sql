-- Which alerts the business wants and from when. It works from day one with these values.
CREATE TABLE alert_setting (
    singleton           boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    low_stock           boolean NOT NULL DEFAULT true,
    expiring            boolean NOT NULL DEFAULT true,
    overdue_credit_days integer NOT NULL DEFAULT 30 CHECK (overdue_credit_days BETWEEN 0 AND 365),
    wallet_pending      boolean NOT NULL DEFAULT true,
    supplier_due_days   integer NOT NULL DEFAULT 3 CHECK (supplier_due_days BETWEEN 0 AND 90),
    layaway_overdue     boolean NOT NULL DEFAULT true,
    work_order_late     boolean NOT NULL DEFAULT true,
    nrus_category       text    CHECK (nrus_category IN ('ONE', 'TWO')),
    daily_summary_hour  integer DEFAULT 21 CHECK (daily_summary_hour BETWEEN 0 AND 23)
);

INSERT INTO alert_setting DEFAULT VALUES;

-- Each person may silence the kinds of alert they do not want.
CREATE TABLE alert_mute (
    person_id uuid NOT NULL,
    kind      text NOT NULL CHECK (kind ~ '^[A-Z_]+$'),
    PRIMARY KEY (person_id, kind)
);

-- Monthly caps of the simplified tax regime, kept as data so they can be updated without code.
CREATE TABLE tax_regime_limit (
    code              text   PRIMARY KEY CHECK (code IN ('ONE', 'TWO')),
    monthly_cap_cents bigint NOT NULL CHECK (monthly_cap_cents > 0),
    warn_percent      integer NOT NULL DEFAULT 80 CHECK (warn_percent BETWEEN 1 AND 100)
);

INSERT INTO tax_regime_limit (code, monthly_cap_cents) VALUES ('ONE', 500000), ('TWO', 800000);

-- What was already sent to each person's phone, so the same alert never arrives twice a day.
CREATE TABLE alert_delivery (
    person_id uuid NOT NULL,
    alert_key text NOT NULL CHECK (length(alert_key) <= 120),
    day       date NOT NULL,
    sent_at   timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (person_id, alert_key, day)
);
