ALTER TABLE notifications ADD COLUMN sequence bigint;
WITH numbered AS (
    SELECT id, row_number() OVER (PARTITION BY recipient_id ORDER BY created_at,id) AS seq
    FROM notifications
)
UPDATE notifications n SET sequence=numbered.seq FROM numbered WHERE n.id=numbered.id;
ALTER TABLE notifications ALTER COLUMN sequence SET NOT NULL;
ALTER TABLE notifications ADD UNIQUE (recipient_id,sequence);
CREATE INDEX notifications_unread_rooms ON notifications(recipient_id,room_id,sequence DESC)
    WHERE read_at IS NULL;

CREATE TABLE notification_sequences (
    user_id bigint PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    last_sequence bigint NOT NULL CHECK (last_sequence >= 0)
);
INSERT INTO notification_sequences SELECT recipient_id,max(sequence) FROM notifications GROUP BY recipient_id;

CREATE TABLE notification_settings (
    user_id bigint PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    chat_enabled boolean NOT NULL DEFAULT true,
    comment_enabled boolean NOT NULL DEFAULT true,
    similar_item_enabled boolean NOT NULL DEFAULT true,
    similarity_threshold numeric(3,2) NOT NULL DEFAULT 0.50
        CHECK (similarity_threshold BETWEEN 0.01 AND 1.00),
    quiet_enabled boolean NOT NULL DEFAULT false,
    quiet_start time NOT NULL DEFAULT '23:00',
    quiet_end time NOT NULL DEFAULT '08:00',
    time_zone varchar(100) NOT NULL DEFAULT 'Asia/Seoul',
    CHECK (quiet_start <> quiet_end)
);

CREATE TABLE notification_chat_push_gates (
    user_id bigint NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    room_id bigint NOT NULL,
    message_id bigint NOT NULL,
    notification_id uuid NOT NULL,
    opened_at timestamptz NOT NULL,
    PRIMARY KEY (user_id,room_id)
);

-- Honor reads from before the notification rollout.
UPDATE notifications n SET read_at=now()
FROM chat_rooms r WHERE n.room_id=r.id AND n.read_at IS NULL
  AND n.message_id <= CASE n.recipient_id
      WHEN r.creator_id THEN r.creator_last_read_message_id
      WHEN r.recipient_id THEN r.recipient_last_read_message_id END;
