package com.finders.domain.notification;

import com.finders.domain.notification.NotificationPreferences.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;

@Repository
@RequiredArgsConstructor
public class NotificationSettingsStore {
    private final JdbcClient jdbc;

    @Transactional(readOnly = true)
    public NotificationPreferences get(long userId) {
        return select(userId, false);
    }

    @Transactional
    public NotificationPreferences patch(long userId, Patch patch) {
        jdbc.sql("INSERT INTO notification_settings(user_id) VALUES (:user) ON CONFLICT DO NOTHING")
                .param("user", userId).update();
        var current = select(userId, true);
        var quiet = current.quietHours();
        if (patch.quietHours() != null) {
            var change = patch.quietHours();
            quiet = new QuietHours(choose(change.enabled(), quiet.enabled()), choose(change.start(), quiet.start()),
                    choose(change.end(), quiet.end()), choose(change.timeZone(), quiet.timeZone()));
        }
        var updated = new NotificationPreferences(choose(patch.chatEnabled(), current.chatEnabled()),
                choose(patch.commentEnabled(), current.commentEnabled()),
                choose(patch.similarItemEnabled(), current.similarItemEnabled()),
                choose(patch.similarityThreshold(), current.similarityThreshold()), quiet);
        jdbc.sql("""
                UPDATE notification_settings SET chat_enabled=:chat,comment_enabled=:comment,
                    similar_item_enabled=:similar,similarity_threshold=:threshold,quiet_enabled=:quiet,
                    quiet_start=:start,quiet_end=:end,time_zone=:zone WHERE user_id=:user
                """).param("user", userId).param("chat", updated.chatEnabled()).param("comment", updated.commentEnabled())
                .param("similar", updated.similarItemEnabled()).param("threshold", updated.similarityThreshold())
                .param("quiet", quiet.enabled()).param("start", quiet.start()).param("end", quiet.end())
                .param("zone", quiet.timeZone()).update();
        return updated;
    }

    private NotificationPreferences select(long userId, boolean lock) {
        return jdbc.sql("SELECT * FROM notification_settings WHERE user_id=:user" + (lock ? " FOR UPDATE" : ""))
                .param("user", userId).query((rs, row) -> new NotificationPreferences(
                        rs.getBoolean("chat_enabled"), rs.getBoolean("comment_enabled"), rs.getBoolean("similar_item_enabled"),
                        rs.getBigDecimal("similarity_threshold"), new QuietHours(rs.getBoolean("quiet_enabled"),
                        rs.getObject("quiet_start", LocalTime.class), rs.getObject("quiet_end", LocalTime.class),
                        rs.getString("time_zone")))).optional().orElse(NotificationPreferences.DEFAULTS);
    }

    private static <T> T choose(T value, T fallback) {
        return value == null ? fallback : value;
    }
}
