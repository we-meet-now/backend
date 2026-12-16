ALTER TABLE public.user_middle_craft
    ADD COLUMN IF NOT EXISTS creator_participant_key VARCHAR(100);
