-- OP-019: password reset tokens. Same columns and storage rule as verification_token (only a SHA-256 hash is
-- kept), but a separate table on purpose: a verification token can never be used to reset a password, because it
-- is not in this table. See PasswordResetToken for the full reasoning.
CREATE TABLE password_reset_token (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    founder_id  UUID        NOT NULL REFERENCES founder (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL,           -- hex SHA-256
    expires_at  TIMESTAMPTZ NOT NULL,           -- 1 hour after creation
    used_at     TIMESTAMPTZ,                    -- set when used; NULL = still usable
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT password_reset_token_hash_unique UNIQUE (token_hash)
);

-- The rate limit asks "was this founder sent a reset email in the last minute?".
CREATE INDEX idx_password_reset_token_founder_created ON password_reset_token (founder_id, created_at);
