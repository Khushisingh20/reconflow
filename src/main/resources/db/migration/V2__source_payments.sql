CREATE TABLE source_payment (
    reconciliation_id uuid NOT NULL REFERENCES reconciliation(id) ON DELETE CASCADE,
    position integer NOT NULL,
    transaction_id varchar(64) NOT NULL,
    ledger boolean NOT NULL,
    currency varchar(3) NOT NULL,
    -- Keep the original decimal scale, including trailing zeros.
    amount varchar(17) NOT NULL,
    PRIMARY KEY (reconciliation_id, position)
);
