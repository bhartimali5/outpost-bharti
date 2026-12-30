-- OP-040: a mentor application (spec p.3 "V2: mentors can apply through a short form"). The mentor row itself (PENDING,
-- unpublished) holds what founders will see once approved; this table holds what only T-Hub may see: the applicant's
-- email and the decision (OP-041 fills decided_at, decided_by and reason).
CREATE TABLE mentor_application (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    mentor_id    UUID         NOT NULL REFERENCES mentor (id) ON DELETE CASCADE,
    email        VARCHAR(255) NOT NULL,
    submitted_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    decided_at   TIMESTAMPTZ,
    -- The admin who decided. If that account is ever deleted the decision stays, with no name on it.
    decided_by   UUID REFERENCES founder (id) ON DELETE SET NULL,
    reason       TEXT,
    CONSTRAINT mentor_application_email_normalized CHECK (email = lower(btrim(email)))
);

-- One application waiting for a decision per email. This is the rule behind "duplicate pending application is a 409",
-- enforced by the database, so two simultaneous submissions cannot both get in. After a decision (decided_at set) the
-- same person may apply again.
CREATE UNIQUE INDEX mentor_application_one_open_per_email ON mentor_application (email) WHERE decided_at IS NULL;

CREATE INDEX idx_mentor_application_mentor_id ON mentor_application (mentor_id);
-- The admin queue (OP-041) lists applications by decision state, oldest first.
CREATE INDEX idx_mentor_application_submitted_at ON mentor_application (submitted_at);
