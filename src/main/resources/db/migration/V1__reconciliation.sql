CREATE TABLE reconciliation (
    id uuid PRIMARY KEY,
    created_at timestamptz NOT NULL,
    request_key varchar(140) NOT NULL UNIQUE,
    fingerprint varchar(64) NOT NULL,
    status varchar(24) NOT NULL CHECK (status IN ('MATCHED', 'HAS_EXCEPTIONS')),
    matched_count integer NOT NULL,
    mismatch_count integer NOT NULL,
    duplicate_count integer NOT NULL,
    missing_ledger_count integer NOT NULL,
    missing_settlement_count integer NOT NULL
);

CREATE INDEX history_order ON reconciliation (created_at DESC, id DESC);
CREATE INDEX history_status ON reconciliation (status, created_at DESC, id DESC);

CREATE TABLE transaction_result (
    reconciliation_id uuid NOT NULL REFERENCES reconciliation(id) ON DELETE CASCADE,
    position integer NOT NULL,
    id varchar(64) NOT NULL,
    status varchar(32) NOT NULL,
    PRIMARY KEY (reconciliation_id, position),
    UNIQUE (reconciliation_id, id)
);
