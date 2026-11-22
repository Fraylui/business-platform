-- Appointments: a customer booked with a professional at a time, charged as a regular sale when served.

-- One row: when the business takes appointments. Days are ISO weekdays, 1 Monday to 7 Sunday.
CREATE TABLE appointment_setting (
    id           boolean     PRIMARY KEY DEFAULT true CHECK (id),
    opens_at     time        NOT NULL DEFAULT '09:00',
    closes_at    time        NOT NULL DEFAULT '20:00',
    closed_days  smallint[]  NOT NULL DEFAULT '{}' CHECK (closed_days <@ ARRAY[1, 2, 3, 4, 5, 6, 7]::smallint[]),
    slot_minutes smallint    NOT NULL DEFAULT 15 CHECK (slot_minutes IN (10, 15, 20, 30, 60)),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT appointment_setting_hours CHECK (closes_at > opens_at)
);
INSERT INTO appointment_setting DEFAULT VALUES;

-- How long each service takes; a service without a row takes 30 minutes.
CREATE TABLE service_duration (
    product_id uuid     PRIMARY KEY REFERENCES product (id) ON DELETE CASCADE,
    minutes    smallint NOT NULL CHECK (minutes BETWEEN 5 AND 480)
);

CREATE TABLE appointment (
    id             uuid        PRIMARY KEY,
    version        integer     NOT NULL DEFAULT 1 CHECK (version > 0),
    branch_id      uuid        NOT NULL REFERENCES branch (id) ON DELETE RESTRICT,
    staff_id       uuid        REFERENCES staff_member (person_id) ON DELETE RESTRICT,
    customer_id    uuid        REFERENCES customer (id) ON DELETE RESTRICT,
    customer_name  text        NOT NULL CHECK (btrim(customer_name) <> '' AND length(customer_name) <= 120),
    customer_phone text        CHECK (customer_phone ~ '^9[0-9]{8}$'),
    starts_at      timestamptz NOT NULL,
    ends_at        timestamptz NOT NULL,
    status         text        NOT NULL DEFAULT 'BOOKED' CHECK (status IN ('BOOKED', 'ARRIVED', 'CHARGED', 'NO_SHOW', 'CANCELLED')),
    status_note    text        CHECK (status_note IS NULL OR (btrim(status_note) <> '' AND length(status_note) <= 200)),
    note           text        CHECK (note IS NULL OR (btrim(note) <> '' AND length(note) <= 300)),
    sale_id        uuid        REFERENCES sale (id) ON DELETE RESTRICT,
    created_by     uuid        NOT NULL,
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT appointment_ends_after_start CHECK (ends_at > starts_at AND ends_at - starts_at <= interval '12 hours'),
    CONSTRAINT appointment_sale_when_charged CHECK ((status = 'CHARGED') = (sale_id IS NOT NULL))
);
CREATE INDEX appointment_branch_day_idx ON appointment (branch_id, starts_at);
CREATE INDEX appointment_staff_day_idx ON appointment (staff_id, starts_at) WHERE staff_id IS NOT NULL;
CREATE INDEX appointment_customer_idx ON appointment (customer_id) WHERE customer_id IS NOT NULL;
CREATE INDEX appointment_phone_idx ON appointment (customer_phone) WHERE customer_phone IS NOT NULL;

CREATE TABLE appointment_service (
    appointment_id  uuid     NOT NULL REFERENCES appointment (id) ON DELETE CASCADE,
    position        smallint NOT NULL CHECK (position BETWEEN 1 AND 10),
    product_id      uuid     NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    presentation_id uuid     NOT NULL,
    name            text     NOT NULL CHECK (btrim(name) <> ''),
    minutes         smallint NOT NULL CHECK (minutes BETWEEN 5 AND 480),
    PRIMARY KEY (appointment_id, position)
);
