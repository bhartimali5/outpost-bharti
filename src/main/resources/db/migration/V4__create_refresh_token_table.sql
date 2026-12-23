-- OP-017: refresh tokens. A founder trades a refresh token for a new access token (15 min) without logging in
-- again. Each refresh token works ONCE: using it revokes it and issues a new one ("rotation").
--
-- Only a SHA-256 hash of the token is stored, never the token itself: a leaked database backup must not hand out
-- working tokens. A fast hash is fine here (unlike passwords, which use BCrypt) because the token is 256 random
-- bits, so there is nothing to guess; and an unsalted hash is what lets us look the token up by its hash.
CREATE TABLE refresh_token (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    founder_id  UUID        NOT NULL REFERENCES founder (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL,           -- hex SHA-256
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked_at  TIMESTAMPTZ,                    -- set when used (rotated) or revoked; NULL = still usable
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT refresh_token_hash_unique UNIQUE (token_hash)
);

-- "Revoke every token of this founder" (password reset, reuse detection) filters by founder.
CREATE INDEX idx_refresh_token_founder_id ON refresh_token (founder_id);
