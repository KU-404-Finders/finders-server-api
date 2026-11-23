package com.finders.domain.notification;

import com.finders.common.enums.PostType;
import com.finders.domain.chat.ChatMessageSent;
import com.finders.domain.chat.ChatMessageRead;
import com.finders.domain.notification.NotificationWork.*;
import com.finders.domain.push.domain.PushPlatform;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.List;
import java.util.Arrays;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class NotificationStore {
    private final JdbcClient jdbc;

    // The same target rule is used when creating, listing and sending comment notifications.
    static final String COMMENT_TARGET_EXISTS = """
            EXISTS (
                SELECT 1 FROM lost_item_comments c JOIN lost_items p ON p.id=c.lost_item_id
                WHERE e.post_type='LOST' AND c.id=e.comment_id AND p.id=e.post_id
                  AND p.user_id=e.recipient_id AND c.user_id=e.sender_id
                UNION ALL
                SELECT 1 FROM found_item_comments c JOIN found_items p ON p.id=c.found_item_id
                WHERE e.post_type='FOUND' AND c.id=e.comment_id AND p.id=e.post_id
                  AND p.user_id=e.recipient_id AND c.user_id=e.sender_id
            )
            """;


    // Use the same active-pair predicate in the inbox and just before sending.
    static final String ACTIVE_MATCH_POSTS = """
            SELECT CASE WHEN e.post_type='FOUND' THEN p.lost_post_id ELSE p.found_post_id END AS own_id
            FROM notification_match_pairs p
            JOIN lost_items l ON l.id=p.lost_post_id AND l.item_status='SEARCHING'
            JOIN found_items f ON f.id=p.found_post_id AND f.item_status='SEARCHING'
            WHERE p.event_id=e.id
              AND ((e.post_type='FOUND' AND f.id=e.post_id AND f.user_id=e.sender_id AND l.user_id=e.recipient_id)
                OR (e.post_type='LOST' AND l.id=e.post_id AND l.user_id=e.sender_id AND f.user_id=e.recipient_id))
            """;

    static final String MATCH_POST_IDS = "ARRAY(" + ACTIVE_MATCH_POSTS + " ORDER BY own_id)";

    void materializeMatch(UUID eventId, long recipientId, String title, String body) {
        jdbc.sql("UPDATE notification_events SET title=:title,body=:body WHERE id=:id")
                .param("id", eventId).param("title", title).param("body", body).update();
        insertNotification(eventId, recipientId, false);
    }

    record MatchTarget(PostType ownPostType, List<Long> ownPostIds) {}

    @Transactional(readOnly = true)
    public Optional<MatchTarget> authorizeMatchDelivery(Delivery job) {
        return jdbc.sql("""
                SELECT
                """ + MATCH_POST_IDS + """
                    AS own_post_ids
                FROM notification_deliveries d
                JOIN notifications n ON n.id=d.notification_id
                JOIN notification_events e ON e.id=n.event_id
                WHERE d.id=:id AND d.status='PROCESSING' AND d.lease_token=:token AND d.lease_until>now()
                  AND n.kind='MATCH' AND n.read_at IS NULL
                """).param("id", job.id()).param("token", job.leaseToken())
                .query((rs, row) -> new MatchTarget(
                        job.postType() == PostType.FOUND ? PostType.LOST : PostType.FOUND,
                        Arrays.asList((Long[]) rs.getArray("own_post_ids").getArray())))
                .optional().filter(target -> !target.ownPostIds().isEmpty());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void appendChat(ChatMessageSent event) {
        if (event.senderId().equals(event.recipientId())) return;
        jdbc.sql("""
                        INSERT INTO notification_events
                            (id,event_key,kind,source_id,room_id,sender_id,recipient_id,title,body)
                        SELECT :id,:key,'CHAT',:message,r.id,u.id,:recipient,
                               left(u.name || ' · ' || COALESCE(r.post_title,'이전 채팅'),200),:body
                        FROM chat_rooms r JOIN users u ON u.id=:sender WHERE r.id=:room
                        ON CONFLICT (event_key) DO NOTHING
                        """).param("id", UUID.randomUUID()).param("key", "CHAT:" + event.messageId())
                .param("message", event.messageId()).param("room", event.roomId())
                .param("sender", event.senderId()).param("recipient", event.recipientId())
                .param("body", preview(event.content())).update();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void appendComment(CommentCreated event) {
        if (event.senderId().equals(event.postOwnerId())) return;
        String posts = switch (event.postType()) {
            case LOST -> "lost_items";
            case FOUND -> "found_items";
        };
        jdbc.sql("""
                INSERT INTO notification_events (
                    id,event_key,kind,source_id,post_type,post_id,comment_id,
                    sender_id,recipient_id,title,body
                )
                SELECT :id,:key,'COMMENT',:comment,:type,p.id,:comment,u.id,p.user_id,
                       left(u.name || ' · ' || p.title,200),:body
                FROM %s p JOIN users u ON u.id=:sender
                WHERE p.id=:post AND p.user_id=:recipient
                ON CONFLICT (event_key) DO NOTHING
                """.formatted(posts))
                .param("id", UUID.randomUUID())
                .param("key", "COMMENT:" + event.postType().name() + ":" + event.commentId())
                .param("comment", event.commentId()).param("type", event.postType().name())
                .param("post", event.postId()).param("sender", event.senderId())
                .param("recipient", event.postOwnerId()).param("body", preview(event.content())).update();
    }

    private String preview(String content) {
        return content.codePointCount(0, content.length()) <= 50 ? content
                : content.substring(0, content.offsetByCodePoints(0, 49)) + "…";
    }

    @Transactional
    public Optional<Event> claimEvent(int maxAttempts, int leaseSeconds) {
        return jdbc.sql("""
                        WITH candidate AS (
                            SELECT id FROM notification_events
                            WHERE status IN ('PENDING','RETRY','PROCESSING') AND attempts < :max
                              AND next_attempt_at <= now() AND (lease_until IS NULL OR lease_until < now())
                            ORDER BY next_attempt_at,created_at,id FOR UPDATE SKIP LOCKED LIMIT 1
                        )
                        UPDATE notification_events e SET status='PROCESSING',attempts=e.attempts+1,
                            lease_token=:token,lease_until=now()+:seconds*interval '1 second'
                        FROM candidate c WHERE e.id=c.id RETURNING e.*
                        """).param("max", maxAttempts).param("seconds", leaseSeconds)
                .param("token", UUID.randomUUID()).query(this::event).optional();
    }

    @Transactional
    public boolean materialize(Event event) {
        if (event.kind() == NotificationKind.COMMENT && !jdbc.sql(
                "SELECT " + COMMENT_TARGET_EXISTS + " FROM notification_events e WHERE e.id=:event")
                .param("event", event.id()).query(Boolean.class).optional().orElse(false)) {
            return eventGuard(event, "CANCELLED", "TARGET_UNAVAILABLE") == 1;
        }
        // Guard first; all following writes roll back together if any fails.
        int changed = eventGuard(event, "DONE", null);
        if (changed == 0) return false;
        // Serialize with ChatService.markRead before inspecting the persisted room cursor.
        boolean alreadyRead = event.kind() == NotificationKind.CHAT
                && jdbc.sql("""
                        SELECT COALESCE(
                            :message <= CASE :recipient
                                WHEN creator_id THEN creator_last_read_message_id
                                WHEN recipient_id THEN recipient_last_read_message_id
                            END,
                            false
                        )
                        FROM chat_rooms
                        WHERE id=:room
                        FOR UPDATE
                        """)
                .param("message", event.messageId())
                .param("recipient", event.recipientId())
                .param("room", event.roomId())
                .query(Boolean.class)
                .optional()
                .orElse(true);
        insertNotification(event.id(), event.recipientId(), alreadyRead);
        return true;
    }

    private void insertNotification(UUID eventId, long recipientId, boolean alreadyRead) {
        long sequence = jdbc.sql("""
                INSERT INTO notification_sequences(user_id,last_sequence) VALUES (:recipient,1)
                ON CONFLICT (user_id) DO UPDATE SET last_sequence=notification_sequences.last_sequence+1
                RETURNING last_sequence
                """).param("recipient", recipientId).query(Long.class).single();
        jdbc.sql("""
                INSERT INTO notifications (
                    id,event_id,recipient_id,kind,room_id,message_id,
                    post_type,post_id,comment_id,title,body,sequence,created_at,read_at
                )
                SELECT :id,id,recipient_id,kind,room_id,CASE WHEN kind='CHAT' THEN source_id END,
                       post_type,post_id,comment_id,title,body,:sequence,created_at,
                       CASE WHEN :alreadyRead THEN now() END
                FROM notification_events WHERE id=:event
                ON CONFLICT (event_id) DO NOTHING
                """).param("id", UUID.randomUUID()).param("event", eventId)
                .param("sequence", sequence).param("alreadyRead", alreadyRead).update();
        if (alreadyRead) return;
        UUID storedId = jdbc.sql("SELECT id FROM notifications WHERE event_id=:event")
                .param("event", eventId).query(UUID.class).single();
        // Snapshot only current registrations; new logins do not receive the entire historical backlog.
        var devices = jdbc.sql("SELECT id,installation_id,platform,updated_at FROM push_devices WHERE user_id=:user")
                .param("user", recipientId).query((rs, n) -> new Device(rs.getLong("id"),
                        rs.getString("installation_id"), rs.getString("platform"),
                        rs.getObject("updated_at", LocalDateTime.class))).list();
        for (Device device : devices) {
            jdbc.sql("""
                            INSERT INTO notification_deliveries
                                (id,notification_id,device_id,installation_id,platform,registered_at)
                            VALUES (:id,:notification,:device,:fid,:platform,:registered)
                            ON CONFLICT (notification_id,device_id) DO NOTHING
                            """).param("id", UUID.randomUUID()).param("notification", storedId)
                    .param("device", device.id()).param("fid", device.fid())
                    .param("platform", device.platform()).param("registered", device.registered()).update();
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void markChatRead(ChatMessageRead event) {
        jdbc.sql("""
                        UPDATE notifications SET read_at=now()
                        WHERE recipient_id=:user AND room_id=:room AND message_id<=:message AND read_at IS NULL
                        """).param("user", event.readerId()).param("room", event.roomId())
                .param("message", event.throughMessageId()).update();
    }

    @Transactional(readOnly = true)
    public boolean authorizeChatDelivery(Delivery job) {
        return jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM notification_deliveries d
                    JOIN notifications n ON n.id=d.notification_id
                    JOIN chat_rooms r ON r.id=n.room_id
                    WHERE d.id=:id AND d.status='PROCESSING' AND d.lease_token=:token AND d.lease_until>now()
                      AND n.read_at IS NULL
                      AND ((r.creator_id=n.recipient_id AND r.creator_hidden_at IS NULL)
                        OR (r.recipient_id=n.recipient_id AND r.recipient_hidden_at IS NULL))
                )
                """).param("id", job.id()).param("token", job.leaseToken()).query(Boolean.class).single();
    }

    @Transactional(readOnly = true)
    public boolean authorizeCommentDelivery(Delivery job) {
        return jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM notification_deliveries d
                    JOIN notifications n ON n.id=d.notification_id
                    JOIN notification_events e ON e.id=n.event_id
                    WHERE d.id=:id AND d.status='PROCESSING' AND d.lease_token=:token AND d.lease_until>now()
                      AND n.kind='COMMENT' AND n.read_at IS NULL AND
                """ + COMMENT_TARGET_EXISTS + ")")
                .param("id", job.id()).param("token", job.leaseToken()).query(Boolean.class).single();
    }

    @Transactional
    public void cancelEvent(Event event) {
        eventGuard(event, "CANCELLED", "BLOCKED");
    }

    private int eventGuard(Event event, String status, String error) {
        return jdbc.sql("""
                        UPDATE notification_events SET status=:status,error_code=:error,lease_token=NULL,lease_until=NULL
                        WHERE id=:id AND status='PROCESSING' AND lease_token=:token AND lease_until > now()
                        """).param("status", status).param("error", error, java.sql.Types.VARCHAR)
                .param("id", event.id()).param("token", event.leaseToken()).update();
    }

    @Transactional
    public void failEvent(Event event, int maxAttempts) {
        jdbc.sql("""
                UPDATE notification_events SET status=CASE WHEN attempts >= :max THEN 'FAILED' ELSE 'RETRY' END,
                    error_code='MATERIALIZE_FAILED',next_attempt_at=now()+interval '60 seconds',
                    lease_token=NULL,lease_until=NULL
                WHERE id=:id AND status='PROCESSING' AND lease_token=:token AND lease_until > now()
                """).param("max", maxAttempts).param("id", event.id()).param("token", event.leaseToken()).update();
    }

    @Transactional
    public Optional<Delivery> claimDelivery(int maxAttempts, int leaseSeconds) {
        return jdbc.sql("""
                        WITH candidate AS (
                            SELECT id FROM notification_deliveries
                            WHERE status IN ('PENDING','RETRY','PROCESSING') AND attempts < :max
                              AND next_attempt_at <= now() AND (lease_until IS NULL OR lease_until < now())
                            ORDER BY next_attempt_at,created_at,id FOR UPDATE SKIP LOCKED LIMIT 1
                        ), claimed AS (
                            UPDATE notification_deliveries d SET status='PROCESSING',attempts=d.attempts+1,
                                lease_token=:token,lease_until=now()+:seconds*interval '1 second'
                            FROM candidate c WHERE d.id=c.id RETURNING d.*
                        )
                        SELECT c.*,n.recipient_id,n.room_id,n.message_id,n.title,n.body,e.sender_id,n.kind,n.post_type,n.post_id,n.comment_id
                        FROM claimed c JOIN notifications n ON n.id=c.notification_id
                        JOIN notification_events e ON e.id=n.event_id
                        """).param("max", maxAttempts).param("seconds", leaseSeconds)
                .param("token", UUID.randomUUID()).query(this::delivery).optional();
    }

    @Transactional
    public boolean finishDelivery(Delivery job, Outcome outcome) {
        int changed = jdbc.sql("""
                UPDATE notification_deliveries SET status=:status,error_code=NULL,lease_token=NULL,lease_until=NULL
                WHERE id=:id AND status='PROCESSING' AND lease_token=:token AND lease_until > now()
                """).param("status", outcome.name()).param("id", job.id()).param("token", job.leaseToken()).update();
        if (changed == 1 && outcome == Outcome.UNREGISTERED) {
            // Cleanup and acknowledgement share a transaction and require the current task lease.
            jdbc.sql("""
                            DELETE FROM push_devices WHERE id=:id AND user_id=:user AND updated_at=:registered
                              AND installation_id=:fid AND platform=:platform
                            """).param("id", job.deviceId()).param("user", job.recipientId())
                    .param("registered", job.registeredAt()).param("fid", job.installationId())
                    .param("platform", job.platform().name()).update();
        }
        return changed == 1;
    }

    @Transactional
    public void failDelivery(Delivery job, int maxAttempts) {
        jdbc.sql("""
                UPDATE notification_deliveries SET status=CASE WHEN attempts >= :max THEN 'FAILED' ELSE 'RETRY' END,
                    error_code='DELIVERY_FAILED',next_attempt_at=now()+least(60*attempts,300)*interval '1 second',
                    lease_token=NULL,lease_until=NULL
                WHERE id=:id AND status='PROCESSING' AND lease_token=:token AND lease_until > now()
                """).param("max", maxAttempts).param("id", job.id()).param("token", job.leaseToken()).update();
    }

    @Transactional
    public void expireExhausted(int eventMax, int deliveryMax, int limit) {
        // Crash on the final attempt must not leave a PROCESSING row forever.
        jdbc.sql("""
                WITH exhausted AS (
                    SELECT id FROM notification_events
                    WHERE status IN ('PENDING','RETRY','PROCESSING') AND attempts >= :max
                      AND (lease_until IS NULL OR lease_until < now())
                    ORDER BY next_attempt_at,id FOR UPDATE SKIP LOCKED LIMIT :limit
                )
                UPDATE notification_events e SET status='FAILED',error_code='ATTEMPTS_EXHAUSTED',lease_token=NULL,lease_until=NULL
                FROM exhausted x WHERE e.id=x.id
                """).param("max", eventMax).param("limit", limit).update();
        jdbc.sql("""
                WITH exhausted AS (
                    SELECT id FROM notification_deliveries
                    WHERE status IN ('PENDING','RETRY','PROCESSING') AND attempts >= :max
                      AND (lease_until IS NULL OR lease_until < now())
                    ORDER BY next_attempt_at,id FOR UPDATE SKIP LOCKED LIMIT :limit
                )
                UPDATE notification_deliveries d SET status='FAILED',error_code='ATTEMPTS_EXHAUSTED',lease_token=NULL,lease_until=NULL
                FROM exhausted x WHERE d.id=x.id
                """).param("max", deliveryMax).param("limit", limit).update();
    }

    private Event event(ResultSet rs, int row) throws SQLException {
        NotificationKind kind =
                NotificationKind.valueOf(rs.getString("kind"));
        String postType = rs.getString("post_type");

        return new Event(
                rs.getObject("id", UUID.class),
                rs.getObject("lease_token", UUID.class),
                rs.getInt("attempts"),
                rs.getLong("sender_id"),
                rs.getLong("recipient_id"),
                rs.getObject("room_id", Long.class),
                kind == NotificationKind.CHAT
                        ? rs.getObject("source_id", Long.class)
                        : null,
                rs.getString("title"),
                rs.getString("body"),
                kind,
                postType == null ? null : PostType.valueOf(postType),
                rs.getObject("post_id", Long.class),
                rs.getObject("comment_id", Long.class)
        );
    }

    private Delivery delivery(ResultSet rs, int row) throws SQLException {
        String postType = rs.getString("post_type");

        return new Delivery(
                rs.getObject("id", UUID.class),
                rs.getObject("lease_token", UUID.class),
                rs.getInt("attempts"),
                rs.getObject("notification_id", UUID.class),
                rs.getLong("sender_id"),
                rs.getLong("recipient_id"),
                rs.getObject("room_id", Long.class),
                rs.getObject("message_id", Long.class),
                rs.getString("title"),
                rs.getString("body"),
                rs.getLong("device_id"),
                rs.getString("installation_id"),
                PushPlatform.valueOf(rs.getString("platform")),
                rs.getObject("registered_at", LocalDateTime.class),
                NotificationKind.valueOf(rs.getString("kind")),
                postType == null ? null : PostType.valueOf(postType),
                rs.getObject("post_id", Long.class),
                rs.getObject("comment_id", Long.class)
        );
    }

    private record Device(long id, String fid, String platform, LocalDateTime registered) {
    }
}
