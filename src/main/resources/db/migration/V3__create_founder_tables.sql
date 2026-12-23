-- OP-016: the member spine (spec p.1-2). One founder row per person, however they sign in.
--
-- The profile columns (founder_name ... city) are nullable on purpose: a founder signs up with only an email
-- (or a Google/LinkedIn account) and fills in the profile during onboarding (OP-023). The CHECK at the bottom
-- makes the database refuse an "onboarded" founder whose required profile is incomplete.

CREATE TABLE founder (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email           VARCHAR(320)  NOT NULL,
    email_verified  BOOLEAN       NOT NULL DEFAULT FALSE,
    password_hash   VARCHAR(255),                         -- NULL for founders who only sign in with Google/LinkedIn
    founder_name    VARCHAR(255),
    startup_name    VARCHAR(255),
    stage_id        UUID REFERENCES stage (id),           -- no cascade: a stage in use cannot be deleted
    sector_id       UUID REFERENCES sector (id),
    city            VARCHAR(100),
    website         VARCHAR(2048),
    onboarded       BOOLEAN       NOT NULL DEFAULT FALSE,
    role            VARCHAR(20)   NOT NULL DEFAULT 'FOUNDER',
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),

    -- Email is the natural key across sign-in methods, so it is unique and always stored trimmed and lower-case.
    -- The constraint names matter: FounderAccountService turns a violation of founder_email_unique into a 409.
    CONSTRAINT founder_email_unique UNIQUE (email),
    CONSTRAINT founder_email_lower_case CHECK (email = lower(btrim(email))),
    CONSTRAINT founder_role_check CHECK (role IN ('FOUNDER', 'ADMIN')),
    CONSTRAINT founder_onboarded_profile_complete CHECK (
        NOT onboarded
        OR (founder_name IS NOT NULL AND startup_name IS NOT NULL AND stage_id IS NOT NULL
            AND sector_id IS NOT NULL AND city IS NOT NULL))
);

-- How a founder signs in. One row per linked sign-in method (spec p.2 "One account per founder, regardless of
-- sign-in method"). provider_subject is the provider's stable id for the person (for Google, the OIDC "sub").
CREATE TABLE founder_identity (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    founder_id        UUID         NOT NULL REFERENCES founder (id) ON DELETE CASCADE,
    provider          VARCHAR(20)  NOT NULL,
    provider_subject  VARCHAR(255) NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),  -- doubles as "linked at" (OP-022)
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT founder_identity_provider_check CHECK (provider IN ('GOOGLE', 'LINKEDIN', 'EMAIL')),
    -- The same Google/LinkedIn account can never belong to two founders.
    CONSTRAINT founder_identity_provider_subject_unique UNIQUE (provider, provider_subject)
);

-- PostgreSQL does not index foreign key columns automatically; "a founder's identities" is the main lookup.
CREATE INDEX idx_founder_identity_founder_id ON founder_identity (founder_id);
