-- PostgreSQL. Stop the old backend before applying; then deploy the post-chat backend.
-- Existing messages and rooms are retained. Run with psql -v ON_ERROR_STOP=1.
BEGIN;

ALTER TABLE chat_rooms
    ADD COLUMN IF NOT EXISTS post_type varchar(10),
    ADD COLUMN IF NOT EXISTS post_id bigint,
    ADD COLUMN IF NOT EXISTS post_title varchar(100),
    ADD COLUMN IF NOT EXISTS last_message_id bigint,
    ADD COLUMN IF NOT EXISTS last_message varchar(2000),
    ADD COLUMN IF NOT EXISTS last_message_at timestamptz,
    ADD COLUMN IF NOT EXISTS last_message_sender_id bigint,
    ADD COLUMN IF NOT EXISTS last_activity_at timestamptz;

-- Populate list previews for old rooms without changing their read cursors.
UPDATE chat_rooms r
SET last_message_id = m.id,
    last_message = m.content,
    last_message_at = m.created_at,
    last_message_sender_id = m.sender_id
FROM (
    SELECT DISTINCT ON (room_id) room_id, id, content, created_at, sender_id
    FROM chat_messages ORDER BY room_id, id DESC
) m
WHERE r.id = m.room_id AND r.last_message_id IS NULL;

UPDATE chat_rooms
SET last_activity_at = COALESCE(last_message_at, created_at)
WHERE last_activity_at IS NULL;

-- The old user-pair-only constraint would prevent a second post's room.
ALTER TABLE chat_rooms DROP CONSTRAINT IF EXISTS uk_chat_room_pair;
DROP INDEX IF EXISTS uk_chat_room_pair;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conrelid = 'chat_rooms'::regclass AND conname = 'uk_chat_room_post_pair') THEN
        ALTER TABLE chat_rooms ADD CONSTRAINT uk_chat_room_post_pair
            UNIQUE (post_type, post_id, participant_low_id, participant_high_id);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_chat_rooms_creator_activity
    ON chat_rooms (creator_id, last_activity_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_chat_rooms_recipient_activity
    ON chat_rooms (recipient_id, last_activity_at DESC, id DESC);

-- Old rooms keep NULL post_type/post_id: their post cannot be inferred safely.
COMMIT;
