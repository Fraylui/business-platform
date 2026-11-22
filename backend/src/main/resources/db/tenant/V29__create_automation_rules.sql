-- Rules the business builds: when an event happens and its conditions hold, the rule tells the owners.
CREATE TABLE automation_rule (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    name       text        NOT NULL CHECK (btrim(name) <> '' AND length(name) <= 80),
    trigger    text        NOT NULL CHECK (trigger IN ('SALE_COMPLETED', 'SALE_VOIDED', 'RETURN_RECORDED', 'CASH_CLOSED')),
    conditions jsonb       NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(conditions) = 'array' AND jsonb_array_length(conditions) <= 3),
    action     text        NOT NULL DEFAULT 'NOTIFY' CHECK (action IN ('NOTIFY')),
    enabled    boolean     NOT NULL DEFAULT true,
    version    integer     NOT NULL DEFAULT 0,
    created_by uuid        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX automation_rule_trigger_idx ON automation_rule (trigger) WHERE enabled;

-- Each time a rule acted, once per rule and event, so a repeated event never tells the owner twice.
CREATE TABLE automation_run (
    id       uuid        PRIMARY KEY DEFAULT uuidv7(),
    rule_id  uuid        NOT NULL REFERENCES automation_rule (id) ON DELETE CASCADE,
    event_id uuid        NOT NULL,
    outcome  text        NOT NULL CHECK (outcome IN ('NOTIFIED', 'OVER_DAILY_LIMIT')),
    detail   text        NOT NULL CHECK (length(detail) <= 300),
    ran_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT automation_run_once UNIQUE (rule_id, event_id)
);

CREATE INDEX automation_run_ran_at_idx ON automation_run (ran_at DESC);
CREATE INDEX automation_run_rule_day_idx ON automation_run (rule_id, ran_at);

-- What the rules said, kept for the inbox in Avisos.
CREATE TABLE automation_notice (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    rule_id    uuid        REFERENCES automation_rule (id) ON DELETE SET NULL,
    event_id   uuid        NOT NULL,
    title      text        NOT NULL CHECK (length(title) <= 80),
    body       text        NOT NULL CHECK (length(body) <= 300),
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX automation_notice_created_at_idx ON automation_notice (created_at DESC);
