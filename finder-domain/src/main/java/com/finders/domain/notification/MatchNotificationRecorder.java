package com.finders.domain.notification;

import com.finders.common.enums.PostType;
import com.finders.domain.embedding.domain.ItemFeaturesChangedEvent;
import com.finders.domain.match.service.ItemMatchCalculator;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** The feature refresh outbox retries this listener if recording does not commit. */
@RequiredArgsConstructor
public class MatchNotificationRecorder {
    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final ItemMatchCalculator calculator;
    private final NotificationStore notifications;

    @EventListener
    @Transactional
    public void record(ItemFeaturesChangedEvent event) {
        PostType type = PostType.valueOf(event.key().type().name());
        long sourceId = event.key().id();
        // Serialize retries and reject superseded refreshes before reading the current features.
        boolean current = jdbc.sql("""
                SELECT true FROM item_search_documents
                WHERE item_type=:type AND item_id=:id AND source_generation=:generation
                  AND feature_refresh_token=:token AND active AND notify_matches
                FOR UPDATE
                """).param("type", type.name()).param("id", sourceId)
                .param("generation", event.sourceGeneration()).param("token", event.refreshToken())
                .query(Boolean.class).optional().orElse(false);
        if (!current) return;

        int claimed = jdbc.sql("""
                INSERT INTO notification_match_refreshes (post_type,post_id,refresh_token)
                VALUES (:type,:id,:token)
                ON CONFLICT (post_type,post_id) DO UPDATE SET refresh_token=EXCLUDED.refresh_token
                WHERE notification_match_refreshes.refresh_token<>EXCLUDED.refresh_token
                """).param("type", type.name()).param("id", sourceId).param("token", event.refreshToken()).update();
        if (claimed == 0) return;

        var scores = calculator.calculateNotificationCandidates(event.key());
        if (scores.isEmpty()) return;
        String sourceTable = type == PostType.FOUND ? "found_items" : "lost_items";
        String ownTable = type == PostType.FOUND ? "lost_items" : "found_items";
        var eligible = jdbc.sql("""
                SELECT source.user_id AS sender, own.user_id AS recipient, own.id, own.title
                FROM %s source
                JOIN %s own ON own.item_status='SEARCHING'
                JOIN jsonb_to_recordset(CAST(:scores AS jsonb)) AS score("postId" bigint,"totalScore" double precision)
                  ON score."postId"=own.id
                LEFT JOIN notification_settings s ON s.user_id=own.user_id
                WHERE source.id=:source AND source.item_status='SEARCHING'
                  AND own.user_id<>source.user_id
                  AND score."totalScore">=COALESCE(s.similarity_threshold,0.50)
                  AND score."totalScore"<=1
                  AND NOT EXISTS (
                      SELECT 1 FROM user_blocks b
                      WHERE (b.blocker_id=source.user_id AND b.blocked_id=own.user_id)
                         OR (b.blocker_id=own.user_id AND b.blocked_id=source.user_id)
                  )
                ORDER BY own.id
                """.formatted(sourceTable, ownTable))
                .param("scores", json.writeValueAsString(scores)).param("source", sourceId)
                .query((rs, row) -> new Candidate(rs.getLong("sender"), rs.getLong("recipient"),
                        rs.getLong("id"), rs.getString("title"))).list();

        Map<Long, List<Candidate>> byRecipient = new TreeMap<>();
        for (Candidate candidate : eligible) {
            byRecipient.computeIfAbsent(candidate.recipient(), ignored -> new ArrayList<>()).add(candidate);
        }
        byRecipient.forEach((recipient, candidates) -> saveGroup(type, sourceId, recipient, event.refreshToken(), candidates));
    }

    private void saveGroup(PostType type, long sourceId, long recipient, UUID refreshToken, List<Candidate> candidates) {
        UUID eventId = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO notification_events (
                    id,event_key,kind,source_id,post_type,post_id,sender_id,recipient_id,title,body,status
                )
                VALUES (:id,:key,'MATCH',:source,:type,:source,:sender,:recipient,'','','DONE')
                """).param("id", eventId).param("key", "MATCH:" + refreshToken + ":" + recipient)
                .param("source", sourceId).param("type", type.name())
                .param("sender", candidates.getFirst().sender()).param("recipient", recipient).update();

        boolean found = type == PostType.FOUND;
        var inserted = jdbc.sql("""
                INSERT INTO notification_match_pairs (lost_post_id,found_post_id,event_id)
                SELECT CASE WHEN :found THEN own_id ELSE :source END,
                       CASE WHEN :found THEN :source ELSE own_id END,:event
                FROM (SELECT value::bigint AS own_id FROM jsonb_array_elements_text(CAST(:ownIds AS jsonb))) ids
                ORDER BY 1,2
                ON CONFLICT (lost_post_id,found_post_id) DO NOTHING
                RETURNING CASE WHEN :found THEN lost_post_id ELSE found_post_id END
                """).param("found", found).param("source", sourceId).param("event", eventId)
                .param("ownIds", json.writeValueAsString(candidates.stream().map(Candidate::ownId).toList()))
                .query(Long.class).list();
        if (inserted.isEmpty()) {
            jdbc.sql("DELETE FROM notification_events WHERE id=:id").param("id", eventId).update();
            return;
        }

        String other = found ? "습득" : "분실";
        String body;
        if (inserted.size() == 1) {
            String ownTitle = candidates.stream().filter(item -> item.ownId() == inserted.getFirst())
                    .findFirst().orElseThrow().title();
            body = "내 글 ‘" + ownTitle + "’와 비슷한 " + other + " 글이 올라왔어요.";
        } else {
            body = "내 글 " + inserted.size() + "건과 비슷한 " + other + " 글이 올라왔어요.";
        }
        notifications.materializeMatch(eventId, recipient, "비슷한 게시글이 올라왔어요", body);
    }

    private record Candidate(long sender, long recipient, long ownId, String title) {}
}
