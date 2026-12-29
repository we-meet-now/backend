BEGIN;

ALTER TABLE chat_notification
    ADD COLUMN IF NOT EXISTS read_at TIMESTAMP;

CREATE INDEX IF NOT EXISTS idx_chat_notification_user_read
    ON chat_notification (user_id, read_at);

COMMIT;
