-- OP-028: partners (companies that will offer Benefits to founders, spec p.6-7). T-Hub enters them in V1 so the
-- list is ready when Benefits goes live in V2. OP-029 adds the offer table that points here.
CREATE TABLE partner (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name       VARCHAR(255)  NOT NULL,
    logo_url   VARCHAR(2048),
    website    VARCHAR(2048),
    featured   BOOLEAN       NOT NULL DEFAULT FALSE,
    sort_order INT           NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT partner_sort_order_check CHECK (sort_order >= 0)
);

-- Names are unique ignoring case: "Acme Cloud" and "acme cloud" are the same partner. A unique INDEX on lower(name),
-- not a UNIQUE constraint, because a constraint cannot be defined on an expression.
CREATE UNIQUE INDEX partner_name_unique ON partner (lower(name));

-- The featured partners are shown first on the Benefits page.
CREATE INDEX idx_partner_featured_sort ON partner (featured, sort_order);
