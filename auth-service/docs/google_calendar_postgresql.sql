CREATE TABLE IF NOT EXISTS google_calendar_connection (
    user_id bigint PRIMARY KEY REFERENCES "user"(user_id) ON DELETE CASCADE,
    google_email varchar(255),
    refresh_token varchar(4096),
    oauth_state varchar(128),
    state_expires_at timestamptz
);
