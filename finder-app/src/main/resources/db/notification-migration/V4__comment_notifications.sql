-- 원본 알림 사건에 댓글 대상을 저장한다.
ALTER TABLE notification_events
    ADD COLUMN post_type varchar(16),
    ADD COLUMN post_id bigint,
    ADD COLUMN comment_id bigint;

ALTER TABLE notification_events
    ALTER COLUMN room_id DROP NOT NULL;

ALTER TABLE notification_events
    DROP CONSTRAINT notification_events_kind_check;

ALTER TABLE notification_events
    ADD CONSTRAINT notification_events_kind_check
        CHECK (kind IN ('CHAT', 'COMMENT')),
    ADD CONSTRAINT notification_events_target_check
        CHECK (
            (
                kind = 'CHAT'
                AND room_id IS NOT NULL
                AND post_type IS NULL
                AND post_id IS NULL
                AND comment_id IS NULL
            )
            OR
            (
                kind = 'COMMENT'
                AND room_id IS NULL
                AND post_type IS NOT NULL
                AND post_type IN ('LOST', 'FOUND')
                AND post_id IS NOT NULL
                AND comment_id IS NOT NULL
                AND source_id = comment_id
            )
        );

-- 사용자에게 보여줄 알림함에도 댓글 대상을 저장한다.
ALTER TABLE notifications
    ADD COLUMN post_type varchar(16),
    ADD COLUMN post_id bigint,
    ADD COLUMN comment_id bigint;

ALTER TABLE notifications
    ALTER COLUMN room_id DROP NOT NULL,
    ALTER COLUMN message_id DROP NOT NULL;

ALTER TABLE notifications
    DROP CONSTRAINT notifications_kind_check;

ALTER TABLE notifications
    ADD CONSTRAINT notifications_kind_check
        CHECK (kind IN ('CHAT', 'COMMENT')),
    ADD CONSTRAINT notifications_target_check
        CHECK (
            (
                kind = 'CHAT'
                AND room_id IS NOT NULL
                AND message_id IS NOT NULL
                AND post_type IS NULL
                AND post_id IS NULL
                AND comment_id IS NULL
            )
            OR
            (
                kind = 'COMMENT'
                AND room_id IS NULL
                AND message_id IS NULL
                AND post_type IS NOT NULL
                AND post_type IN ('LOST', 'FOUND')
                AND post_id IS NOT NULL
                AND comment_id IS NOT NULL
            )
        );