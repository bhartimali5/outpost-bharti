-- OP-020: one-time login codes for Google (and later LinkedIn) sign-in.
--
-- After Google sends the founder back to us, we redirect the browser to the frontend with a short-lived code in
-- the URL, not the tokens themselves: URLs end up in browser history and server logs. The frontend immediately
-- trades the code for the token pair (POST /api/v1/auth/oauth/exchange). A code works once, for 1 minute, and only
-- its SHA-256 hash is stored, the same rules as the other one-time tokens.
CREATE TABLE oauth_login_code (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    founder_id  UUID        NOT NULL REFERENCES founder (id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT oauth_login_code_hash_unique UNIQUE (token_hash)
);

CREATE INDEX idx_oauth_login_code_founder_id ON oauth_login_code (founder_id);
