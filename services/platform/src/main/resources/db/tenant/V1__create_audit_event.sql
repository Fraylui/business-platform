-- Records who did what. Rows are append-only: corrections are new events.
CREATE TABLE audit_event (
    id          uuid        PRIMARY KEY DEFAULT uuidv7(),
    occurred_at timestamptz NOT NULL DEFAULT now(),
    actor_type  text        NOT NULL CHECK (actor_type IN ('user', 'staff', 'system')),
    actor_id    uuid,
    action      text        NOT NULL CHECK (btrim(action) <> ''),
    target_type text        NOT NULL CHECK (btrim(target_type) <> ''),
    target_id   text,
    details     jsonb       NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(details) = 'object'),
    CONSTRAINT audit_event_actor_required CHECK (actor_type = 'system' OR actor_id IS NOT NULL)
);

CREATE INDEX audit_event_occurred_at_idx ON audit_event (occurred_at DESC);
CREATE INDEX audit_event_target_idx ON audit_event (target_type, target_id, occurred_at DESC);

CREATE FUNCTION reject_audit_event_change() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION 'audit_event is append-only' USING ERRCODE = 'integrity_constraint_violation';
END;
$$;

CREATE TRIGGER audit_event_no_row_change
    BEFORE UPDATE OR DELETE ON audit_event
    FOR EACH ROW EXECUTE FUNCTION reject_audit_event_change();

CREATE TRIGGER audit_event_no_truncate
    BEFORE TRUNCATE ON audit_event
    FOR EACH STATEMENT EXECUTE FUNCTION reject_audit_event_change();
