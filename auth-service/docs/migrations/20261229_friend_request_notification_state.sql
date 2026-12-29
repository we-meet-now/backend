BEGIN;

ALTER TABLE friend
    ADD COLUMN IF NOT EXISTS request_notification_read_at TIMESTAMP,
    ADD COLUMN IF NOT EXISTS request_notification_deleted_at TIMESTAMP;

COMMIT;
