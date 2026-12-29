CREATE TABLE app_account (
    username varchar(48) PRIMARY KEY,
    password_hash varchar(100) NOT NULL,
    role varchar(12) NOT NULL DEFAULT 'ANALYST'
        CHECK (role IN ('ANALYST', 'REVIEWER', 'ADMIN'))
);

-- A NULL owner quarantines pre-authentication reports, even from admins.
ALTER TABLE reconciliation ADD COLUMN owner_name varchar(48) REFERENCES app_account(username);
ALTER TABLE reconciliation DROP CONSTRAINT reconciliation_request_key_key;
ALTER TABLE reconciliation ADD UNIQUE (owner_name, request_key);
CREATE INDEX owner_history ON reconciliation (owner_name, created_at DESC, id DESC);
CREATE INDEX owner_status ON reconciliation (owner_name, status, created_at DESC, id DESC);
