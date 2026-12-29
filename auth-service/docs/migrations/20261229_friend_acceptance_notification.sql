BEGIN;

ALTER TABLE friend
    ADD COLUMN IF NOT EXISTS acceptance_notification_created_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS acceptance_notification_read_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS acceptance_notification_deleted_at TIMESTAMP;

COMMIT;
