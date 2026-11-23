ALTER TABLE notification_events
    DROP CONSTRAINT notification_events_kind_check,
    DROP CONSTRAINT notification_events_target_check,
    ADD CONSTRAINT notification_events_target_check CHECK (
        (kind = 'CHAT' AND room_id IS NOT NULL
            AND post_type IS NULL AND post_id IS NULL AND comment_id IS NULL)
        OR (kind IN ('COMMENT', 'MATCH') AND room_id IS NULL
            AND post_type IS NOT NULL AND post_type IN ('LOST', 'FOUND') AND post_id IS NOT NULL
            AND ((kind = 'COMMENT' AND comment_id IS NOT NULL AND source_id = comment_id)
                OR (kind = 'MATCH' AND comment_id IS NULL AND source_id = post_id)))
    );

ALTER TABLE notifications
    DROP CONSTRAINT notifications_kind_check,
    DROP CONSTRAINT notifications_target_check,
    ADD CONSTRAINT notifications_target_check CHECK (
        (kind = 'CHAT' AND room_id IS NOT NULL AND message_id IS NOT NULL
            AND post_type IS NULL AND post_id IS NULL AND comment_id IS NULL)
        OR (kind IN ('COMMENT', 'MATCH') AND room_id IS NULL
            AND message_id IS NULL
            AND post_type IS NOT NULL AND post_type IN ('LOST', 'FOUND') AND post_id IS NOT NULL
            AND ((kind = 'COMMENT' AND comment_id IS NOT NULL )
                OR (kind = 'MATCH' AND comment_id IS NULL )))
    );

CREATE TABLE notification_match_pairs (
    lost_post_id bigint NOT NULL,
    found_post_id bigint NOT NULL,
    event_id uuid NOT NULL REFERENCES notification_events(id) ON DELETE CASCADE,
    PRIMARY KEY (lost_post_id, found_post_id)
);
CREATE INDEX notification_match_pairs_event ON notification_match_pairs(event_id);

CREATE TABLE notification_match_refreshes (
    post_type varchar(16) NOT NULL CHECK (post_type IN ('LOST', 'FOUND')),
    post_id bigint NOT NULL,
    refresh_token uuid NOT NULL,
    PRIMARY KEY (post_type, post_id)
);
