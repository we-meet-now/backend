ALTER TABLE google_calendar_connection
    ADD COLUMN IF NOT EXISTS write_authorized boolean NOT NULL DEFAULT false;

CREATE TABLE IF NOT EXISTS google_calendar_sync (
    user_id bigint PRIMARY KEY REFERENCES google_calendar_connection(user_id) ON DELETE CASCADE,
    account_email varchar(255) NOT NULL,
    sync_token text,
    channel_id varchar(64) UNIQUE,
    channel_token_hash varchar(64),
    resource_id varchar(255),
    channel_expires_at timestamptz,
    next_watch_attempt_at timestamptz,
    next_sync_attempt_at timestamptz,
    dirty boolean NOT NULL DEFAULT true,
    last_synced_at timestamptz
);

CREATE TABLE IF NOT EXISTS google_calendar_event (
    user_id bigint NOT NULL REFERENCES google_calendar_connection(user_id) ON DELETE CASCADE,
    event_id varchar(1024) NOT NULL,
    event_data text NOT NULL,
    PRIMARY KEY (user_id, event_id)
);
