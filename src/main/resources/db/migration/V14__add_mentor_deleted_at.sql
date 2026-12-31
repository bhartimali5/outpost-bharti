-- OP-041: soft delete.
-- Renamed from V13b to V14 so Flyway picks it up (V13b was not a valid repeatable migration name).
-- OP-041: soft delete. A mentor who is removed from the live list is unpublished and timestamped here, never deleted,
-- so the application row (and the reason a reviewer gave) is preserved for audit.
ALTER TABLE mentor ADD COLUMN deleted_at TIMESTAMPTZ;
CREATE INDEX idx_mentor_deleted_at ON mentor (deleted_at) WHERE deleted_at IS NOT NULL;
