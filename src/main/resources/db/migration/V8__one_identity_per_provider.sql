-- OP-022: a founder has at most ONE sign-in method per provider (one Google account, one LinkedIn account, one
-- email login). Account linking (OP-022) and unlinking (OP-024, DELETE /me/identities/{provider}) both rely on it.
--
-- It also guards an account takeover: if Google could be linked twice, a second Google account that happens to
-- carry the same email (for example after an address was recycled) could be attached to the founder.
ALTER TABLE founder_identity
    ADD CONSTRAINT founder_identity_founder_provider_unique UNIQUE (founder_id, provider);

-- The new unique index starts with founder_id, so it already serves "a founder's identities": the separate index
-- from V3 is now redundant (and every extra index slows writes).
DROP INDEX idx_founder_identity_founder_id;
