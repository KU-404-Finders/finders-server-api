package com.finders.domain.notification;

import com.finders.common.enums.PostType;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Arrays;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationInbox {
    private final JdbcClient jdbc;

    private static final String VISIBLE = """
            FROM notifications n JOIN notification_events e ON e.id=n.event_id
            LEFT JOIN chat_rooms r ON r.id=n.room_id
            WHERE n.recipient_id=:user
              AND ((n.kind='CHAT' AND ((r.creator_id=:user AND r.creator_hidden_at IS NULL)
                OR (r.recipient_id=:user AND r.recipient_hidden_at IS NULL)))
                OR (n.kind='COMMENT' AND
            """ + NotificationStore.COMMENT_TARGET_EXISTS + """
                ) OR (n.kind='MATCH' AND EXISTS (
            """ + NotificationStore.ACTIVE_MATCH_POSTS + """
                )))
              AND NOT EXISTS (SELECT 1 FROM user_blocks b
                  WHERE (b.blocker_id=:user AND b.blocked_id=e.sender_id)
                     OR (b.blocker_id=e.sender_id AND b.blocked_id=:user))
            """;

    public record Item(UUID id, String type, Long roomId, Long messageId, String title, String body,
                       long sequence, Instant createdAt, Instant readAt, long unreadMessages,
                       PostType postType, Long postId, Long commentId, PostType ownPostType, List<Long> ownPostIds) {}
    public record Page(List<Item> items, long snapshotSequence, Long nextBeforeSequence) {}

    @Transactional(readOnly = true)
    public Page page(long userId, Long snapshot, Long before, int limit) {
        if (limit < 1 || limit > 100 || (snapshot == null) != (before == null)
                || (snapshot != null && (snapshot < 0 || before < 1 || before > snapshot))) {
            throw new IllegalArgumentException("알림 페이지 범위를 확인해 주세요.");
        }
        long latest = latestSequence(userId);
        long boundary = snapshot == null ? latest : Math.min(snapshot, latest);
        // Apply the cursor after grouping so an unread room cannot recur on the next page.
        List<Item> rows = jdbc.sql("""
                WITH visible AS (SELECT n.*, CASE WHEN n.kind='MATCH' THEN
                """ + NotificationStore.MATCH_POST_IDS + """
                    END AS own_post_ids
                """ + VISIBLE + """
                    AND n.sequence<=:snapshot
                ), ranked AS (
                    SELECT visible.*,
                        row_number() OVER (PARTITION BY kind, room_id, CASE WHEN read_at IS NOT NULL OR kind<>'CHAT' THEN id END
                            ORDER BY sequence DESC) AS rank,
                        count(*) OVER (PARTITION BY kind, room_id, CASE WHEN read_at IS NOT NULL OR kind<>'CHAT' THEN id END) AS group_size,
                        first_value(message_id) OVER newest_message AS latest_message_id,
                        first_value(title) OVER newest_message AS latest_title,
                        first_value(body) OVER newest_message AS latest_body,
                        first_value(created_at) OVER newest_message AS latest_created_at
                    FROM visible
                    WINDOW newest_message AS (PARTITION BY kind, room_id, CASE WHEN read_at IS NOT NULL OR kind<>'CHAT' THEN id END
                        ORDER BY message_id DESC)
                )
                SELECT * FROM ranked WHERE rank=1 AND (:first OR sequence<:before)
                ORDER BY sequence DESC LIMIT :limit
                """).param("user", userId).param("snapshot", boundary).param("first", before == null)
                .param("before", before == null ? 0L : before).param("limit", limit + 1)
                .query((rs, row) -> {
                    OffsetDateTime readAt = rs.getObject("read_at", OffsetDateTime.class);
                    String kind = rs.getString("kind");
                    String postTypeValue = rs.getString("post_type");
                    PostType postType = postTypeValue == null ? null : PostType.valueOf(postTypeValue);
                    var ownIds = rs.getArray("own_post_ids");
                    PostType ownType = "MATCH".equals(kind)
                            ? (postType == PostType.FOUND ? PostType.LOST : PostType.FOUND) : null;
                    return new Item(rs.getObject("id", UUID.class), kind, rs.getObject("room_id", Long.class),
                            rs.getObject("latest_message_id", Long.class), rs.getString("latest_title"), rs.getString("latest_body"), rs.getLong("sequence"),
                            rs.getObject("latest_created_at", OffsetDateTime.class).toInstant(),
                            readAt == null ? null : readAt.toInstant(), readAt == null ? rs.getLong("group_size") : 0,
                            postType, rs.getObject("post_id", Long.class), rs.getObject("comment_id", Long.class),
                            ownType, ownIds == null ? null : Arrays.asList((Long[]) ownIds.getArray()));
                }).list();
        List<Item> items = List.copyOf(rows.subList(0, Math.min(limit, rows.size())));
        return new Page(items, boundary, rows.size() > limit ? items.getLast().sequence() : null);
    }

    @Transactional(readOnly = true)
    public long unreadCount(long userId) {
        return jdbc.sql("SELECT count(DISTINCT CASE WHEN n.kind='CHAT' THEN 'CHAT:' || n.room_id ELSE n.id::text END) " + VISIBLE + " AND n.read_at IS NULL")
                .param("user", userId).query(Long.class).single();
    }

    @Transactional
    public boolean readOne(long userId, UUID id) {
        var item = jdbc.sql("SELECT n.kind,n.room_id,n.sequence,n.read_at " + VISIBLE + " AND n.id=:id")
                .param("user", userId).param("id", id)
                .query((rs, row) -> new ReadTarget(rs.getString("kind"), rs.getObject("room_id", Long.class), rs.getLong("sequence"),
                        rs.getObject("read_at") != null)).optional();
        if (item.isEmpty()) return false;
        var target = item.get();
        if (!target.read()) {
            if (target.kind().equals("CHAT")) {
                readThrough(userId, target.roomId(), target.sequence());
            } else {
                jdbc.sql("UPDATE notifications SET read_at=now() WHERE id=:id AND recipient_id=:user AND read_at IS NULL")
                        .param("id", id).param("user", userId).update();
            }
        }
        return true;
    }

    @Transactional
    public int readThrough(long userId, Long roomId, long sequence) {
        if (sequence < 0 || (roomId != null && roomId < 1)) {
            throw new IllegalArgumentException("알림 읽음 범위를 확인해 주세요.");
        }
        long boundary = Math.min(sequence, latestSequence(userId));
        return jdbc.sql("UPDATE notifications SET read_at=now() WHERE id IN (SELECT n.id "
                + VISIBLE + " AND n.read_at IS NULL AND n.sequence<=:sequence"
                + (roomId == null ? "" : " AND n.room_id=:room") + ") AND read_at IS NULL")
                .param("user", userId).param("sequence", boundary)
                .params(roomId == null ? java.util.Map.of() : java.util.Map.of("room", roomId)).update();
    }

    private long latestSequence(long userId) {
        return jdbc.sql("SELECT last_sequence FROM notification_sequences WHERE user_id=:user")
                .param("user", userId).query(Long.class).optional().orElse(0L);
    }

    private record ReadTarget(String kind, Long roomId, long sequence, boolean read) {}
}
