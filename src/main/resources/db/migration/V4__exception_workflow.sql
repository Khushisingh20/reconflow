CREATE TABLE exception_case (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    report_id uuid NOT NULL,
    transaction_id varchar(64) NOT NULL,
    UNIQUE (report_id, transaction_id),
    FOREIGN KEY (report_id, transaction_id) REFERENCES transaction_result(reconciliation_id, id),
    reviewer varchar(48) REFERENCES app_account(username),
    status varchar(16) NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN','PENDING_REVIEW','REJECTED','RESOLVED')),
    version integer NOT NULL DEFAULT 0,
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK ((status = 'OPEN') = (reviewer IS NULL))
);
CREATE INDEX assigned_queue ON exception_case (reviewer, status, updated_at DESC);
CREATE INDEX payment_lookup ON source_payment (reconciliation_id, transaction_id);

CREATE TABLE exception_event (
    case_id uuid NOT NULL REFERENCES exception_case(id),
    version integer NOT NULL,
    actor varchar(48) NOT NULL,
    occurred_at timestamptz NOT NULL,
    previous_status varchar(16),
    new_status varchar(16) NOT NULL,
    reviewer varchar(48),
    comments text NOT NULL,
    PRIMARY KEY (case_id, version)
);

CREATE FUNCTION prevent_event_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Exception audit events are append-only';
END;
$$;
CREATE TRIGGER immutable_events BEFORE UPDATE OR DELETE OR TRUNCATE ON exception_event
FOR EACH STATEMENT EXECUTE FUNCTION prevent_event_mutation();

CREATE FUNCTION log_exception_open() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO exception_event(case_id, version, actor, occurred_at, new_status, comments)
    VALUES (NEW.id, 0, 'SYSTEM', NEW.updated_at, 'OPEN', 'Exception opened for investigation.');
    RETURN NEW;
END;
$$;
CREATE TRIGGER log_open AFTER INSERT ON exception_case
FOR EACH ROW EXECUTE FUNCTION log_exception_open();

-- No owner is inferred for reports created before authentication.
INSERT INTO exception_case(report_id, transaction_id)
SELECT t.reconciliation_id, t.id FROM transaction_result t
JOIN reconciliation r ON r.id = t.reconciliation_id
WHERE t.status <> 'MATCH' AND r.owner_name IS NOT NULL;

CREATE FUNCTION open_exception() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO exception_case(report_id, transaction_id) VALUES (NEW.reconciliation_id, NEW.id);
    RETURN NEW;
END;
$$;
CREATE TRIGGER open_unmatched AFTER INSERT ON transaction_result
FOR EACH ROW WHEN (NEW.status <> 'MATCH') EXECUTE FUNCTION open_exception();
