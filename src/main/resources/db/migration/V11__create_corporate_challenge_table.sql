-- OP-030: corporate challenges (spec p.4). A corporate posts a problem; founders can respond. Some challenges carry an
-- optional detail section (problem statement, what the corporate is looking for, eligibility, timeline, offer type).
CREATE TABLE corporate_challenge (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    corporate_name    VARCHAR(255)  NOT NULL,
    corporate_logo_url VARCHAR(2048),
    title             VARCHAR(255)  NOT NULL,
    -- No ON DELETE CASCADE: a sector in use cannot be deleted (OP-025 turns that into a 409).
    sector_id         UUID          NOT NULL REFERENCES sector (id),
    theme             VARCHAR(100)  NOT NULL,
    deadline          DATE          NOT NULL,
    status            VARCHAR(10)   NOT NULL DEFAULT 'OPEN',
    apply_url         VARCHAR(2048) NOT NULL,
    published         BOOLEAN       NOT NULL DEFAULT FALSE,
    has_detail        BOOLEAN       NOT NULL DEFAULT FALSE,
    problem_statement TEXT,
    looking_for       TEXT,
    eligibility       TEXT,
    timeline          TEXT,
    offer_type        VARCHAR(20),
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT corporate_challenge_status_check CHECK (status IN ('OPEN', 'CLOSED')),
    CONSTRAINT corporate_challenge_offer_type_check
        CHECK (offer_type IS NULL OR offer_type IN ('PILOT', 'POC', 'PARTNERSHIP')),
    -- has_detail is DERIVED: true exactly when the problem statement has text. The application computes it
    -- (Challenge.setProblemStatement), and this CHECK makes the database refuse any row where the two disagree,
    -- for example one written by a hand-run SQL script. See the note below for why it is stored at all.
    CONSTRAINT corporate_challenge_has_detail_consistent
        CHECK (has_detail = (problem_statement IS NOT NULL AND btrim(problem_statement) <> ''))
);

-- Why a stored column plus a CHECK, not a GENERATED column: with a generated column Hibernate does not know the
-- value after saving until it reads the row again, so a freshly saved entity would show a stale has_detail. Computing
-- it in the entity keeps the object right at all times, and the CHECK keeps the table right. Storing it (instead of
-- testing problem_statement every time) lets the listing filter and show the "has detail" flag from a small column.

-- The founder listing filters on published + status, sorts by deadline, and filters by sector.
CREATE INDEX idx_corporate_challenge_published_status ON corporate_challenge (published, status);
CREATE INDEX idx_corporate_challenge_deadline ON corporate_challenge (deadline);
CREATE INDEX idx_corporate_challenge_sector_id ON corporate_challenge (sector_id);
