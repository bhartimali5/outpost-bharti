-- OP-018: email verification tokens. A new founder proves they own their email by opening a link that carries
-- a one-time token. Same storage rule as refresh tokens: only a SHA-256 hash is kept, never the token itself.
CREATE TABLE verification_token (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    founder_id  UUID        NOT NULL REFERENCES founder (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL,           -- hex SHA-256
    expires_at  TIMESTAMPTZ NOT NULL,           -- 24 hours after creation
    used_at     TIMESTAMPTZ,                    -- set when used; NULL = still usable
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT verification_token_hash_unique UNIQUE (token_hash)
);

-- The resend rate limit asks "has this founder been sent a token in the last minute?".
CREATE INDEX idx_verification_token_founder_created ON verification_token (founder_id, created_at);
