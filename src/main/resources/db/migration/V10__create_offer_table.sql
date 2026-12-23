-- OP-029: offers made by partners (spec p.7 Benefits). T-Hub enters them in V1; founders see them from V2.
CREATE TABLE offer (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    -- No ON DELETE CASCADE: a partner that still has offers cannot be deleted (OP-028 turns this into a 409).
    partner_id       UUID          NOT NULL REFERENCES partner (id),
    headline         VARCHAR(255)  NOT NULL,
    category         VARCHAR(30)   NOT NULL,
    eligibility_note TEXT,
    what_you_get     TEXT          NOT NULL,
    how_to_claim     TEXT          NOT NULL,
    claim_url        VARCHAR(2048),
    claim_code       VARCHAR(255),
    valid_until      DATE,                         -- NULL means the offer does not expire
    published        BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT offer_category_check CHECK (category IN ('CLOUD', 'DEV_TOOLS', 'BUSINESS_TOOLS', 'SERVICES'))
);

-- The admin list filters by partner; the founder list (V2) will filter by published and valid_until.
CREATE INDEX idx_offer_partner_id ON offer (partner_id);
CREATE INDEX idx_offer_published_valid_until ON offer (published, valid_until);
