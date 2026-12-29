-- OP-036: mentors and their expertise tags (spec p.3 "Connect to People"). Booking runs on cal.com, so every mentor
-- has a calcom_url; Outpost stores no bookings.
CREATE TABLE mentor (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name         VARCHAR(255)  NOT NULL,
    photo_url    VARCHAR(2048),
    headline     VARCHAR(255)  NOT NULL,           -- role + company, for example "CTO at Acme"
    bio          TEXT,
    experience   TEXT,
    calcom_url   VARCHAR(2048) NOT NULL,
    -- Optional: the stage and sector the mentor focuses on. No cascade: a stage or sector in use cannot be deleted.
    stage_id     UUID REFERENCES stage (id),
    sector_id    UUID REFERENCES sector (id),
    -- SEEDED is kept from the story's list. Mentors loaded from T-Hub's list (OP-037) are stored as APPROVED + published.
    status       VARCHAR(10)   NOT NULL DEFAULT 'PENDING',
    published    BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT mentor_status_check CHECK (status IN ('SEEDED', 'PENDING', 'APPROVED', 'REJECTED')),
    -- A mentor who is waiting for approval or was rejected must never be visible to founders.
    CONSTRAINT mentor_published_requires_approval CHECK (NOT published OR status = 'APPROVED')
);

CREATE INDEX idx_mentor_published_status ON mentor (published, status);
CREATE INDEX idx_mentor_stage_id ON mentor (stage_id);
CREATE INDEX idx_mentor_sector_id ON mentor (sector_id);

-- Links (LinkedIn, website, ...) are a table, not a jsonb column: each link is validated by the schema (label and url
-- are required, lengths are limited), its order is kept in position, and nothing needs JSON parsing in the application.
CREATE TABLE mentor_link (
    mentor_id UUID          NOT NULL REFERENCES mentor (id) ON DELETE CASCADE,
    position  INT           NOT NULL,
    label     VARCHAR(100)  NOT NULL,
    url       VARCHAR(2048) NOT NULL,
    PRIMARY KEY (mentor_id, position)
);

-- Expertise tags: a shared vocabulary ("Fundraising", "Go-to-market"), many mentors per tag, many tags per mentor.
CREATE TABLE expertise_tag (
    id   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(100) NOT NULL
);
-- Names are unique ignoring case ("fundraising" and "Fundraising" are one tag): a unique INDEX on lower(name), because
-- a UNIQUE constraint cannot be defined on an expression.
CREATE UNIQUE INDEX expertise_tag_name_unique ON expertise_tag (lower(name));

CREATE TABLE mentor_expertise (
    mentor_id UUID NOT NULL REFERENCES mentor (id) ON DELETE CASCADE,
    -- No cascade: a tag that mentors use cannot be deleted.
    tag_id    UUID NOT NULL REFERENCES expertise_tag (id),
    PRIMARY KEY (mentor_id, tag_id)
);
-- The primary key serves "the tags of a mentor". This index serves the other direction, "the mentors with a tag",
-- which is what the expertise multi-select filter (OP-038) asks.
CREATE INDEX idx_mentor_expertise_tag_id ON mentor_expertise (tag_id);
