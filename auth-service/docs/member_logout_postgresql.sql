CREATE TABLE IF NOT EXISTS revoked_member_token (
    token_hash varchar(64) PRIMARY KEY,
    expires_at timestamptz NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_revoked_member_token_expiry
    ON revoked_member_token (expires_at);
