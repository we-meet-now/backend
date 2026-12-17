-- Apply before deploying the user-place API when automatic schema updates are disabled.
ALTER TABLE "user_place"
    ADD COLUMN IF NOT EXISTS place_type varchar(10),
    ADD COLUMN IF NOT EXISTS nickname varchar(100),
    ADD COLUMN IF NOT EXISTS latitude double precision,
    ADD COLUMN IF NOT EXISTS longitude double precision;
