package com.finders.app.notification;

import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

@EnabledIfEnvironmentVariable(named = "NOTIFICATION_TEST_JDBC_URL", matches = ".+")
class NotificationMigrationTest {
    @ParameterizedTest
    @ValueSource(strings = {"LOST", "FOUND"})
    void separateFlywayHistoryMigratesExistingSchemaAndValidatesOnRestart(String postType) throws Exception {
        String base = System.getenv("NOTIFICATION_TEST_JDBC_URL");
        var admin = new DriverManagerDataSource(base, "postgres", "");
        String schema = "notification_test_" + UUID.randomUUID().toString().replace("-", "");
        JdbcClient.create(admin).sql("CREATE SCHEMA " + schema).update();
        var source = new DriverManagerDataSource(base + (base.contains("?") ? "&" : "?")
                + "currentSchema=" + schema, "postgres", "");
        var jdbc = JdbcClient.create(source);
        try {
            jdbc.sql("CREATE TABLE users(id bigint PRIMARY KEY)").update();
            jdbc.sql("""
                    CREATE TABLE chat_rooms(id bigint PRIMARY KEY,creator_id bigint,recipient_id bigint,
                        creator_last_read_message_id bigint,recipient_last_read_message_id bigint)
                    """).update();
            jdbc.sql("INSERT INTO users VALUES (1),(2)").update();
            jdbc.sql("INSERT INTO chat_rooms VALUES (10,1,2,null,20)").update();
            org.flywaydb.core.Flyway.configure().dataSource(source).locations("classpath:db/notification-migration")
                    .table("flyway_notification_schema_history").baselineVersion("0").baselineOnMigrate(true)
                    .target("1").load().migrate();
            UUID event = UUID.randomUUID();
            jdbc.sql("""
                    INSERT INTO notification_events(id,event_key,kind,source_id,room_id,sender_id,recipient_id,title,body)
                    VALUES (:event,'CHAT:20','CHAT',20,10,1,2,'existing','message')
                    """).param("event", event).update();
            jdbc.sql("""
                    INSERT INTO notifications(id,event_id,recipient_id,kind,room_id,message_id,title,body)
                    VALUES (:id,:event,2,'CHAT',10,20,'existing','message')
                    """).param("id", UUID.randomUUID()).param("event", event).update();
            var bootstrap = new NotificationSchemaBootstrap();
            var emf = mock(EntityManagerFactory.class);
            bootstrap.notificationSchemaReady(source, emf);
            bootstrap.notificationSchemaReady(source, emf);
            assertThat(jdbc.sql("SELECT count(*) FROM flyway_notification_schema_history WHERE success AND version IN ('1','2','3','4','5')")
                    .query(Long.class).single()).isEqualTo(5);
            assertThat(jdbc.sql("SELECT to_regclass('notification_chat_push_gates') IS NULL")
                    .query(Boolean.class).single()).isTrue();
            assertThat(jdbc.sql("SELECT count(*) FROM notification_events").query(Long.class).single()).isEqualTo(1);
            assertThat(jdbc.sql("SELECT count(*) FROM notifications WHERE sequence=1 AND read_at IS NOT NULL").query(Long.class).single()).isEqualTo(1);
            assertThat(jdbc.sql("SELECT count(*) FROM notification_deliveries").query(Long.class).single()).isZero();

            UUID commentEvent = UUID.randomUUID();
            jdbc.sql("""
                    INSERT INTO notification_events (
                        id,event_key,kind,source_id,post_type,post_id,comment_id,
                        sender_id,recipient_id,title,body
                    )
                    VALUES (:id,:key,'COMMENT',30,:type,100,30,1,2,'new comment','comment body')
                    """).param("id", commentEvent).param("key", "COMMENT:" + postType + ":30")
                    .param("type", postType).update();
            jdbc.sql("""
                    INSERT INTO notifications (
                        id,event_id,recipient_id,kind,post_type,post_id,comment_id,title,body,sequence
                    )
                    VALUES (:id,:event,2,'COMMENT',:type,100,30,'new comment','comment body',2)
                    """).param("id", UUID.randomUUID()).param("event", commentEvent)
                    .param("type", postType).update();
            assertThat(jdbc.sql("""
                    SELECT count(*) FROM notification_events
                    WHERE id=:id AND kind='COMMENT' AND post_type=:type
                      AND post_id=100 AND comment_id=30 AND source_id=30 AND room_id IS NULL
                    """).param("id", commentEvent).param("type", postType)
                    .query(Long.class).single()).isEqualTo(1);
            assertThat(jdbc.sql("""
                    SELECT count(*) FROM notifications
                    WHERE event_id=:event AND kind='COMMENT' AND post_type=:type
                      AND post_id=100 AND comment_id=30 AND room_id IS NULL AND message_id IS NULL
                    """).param("event", commentEvent).param("type", postType)
                    .query(Long.class).single()).isEqualTo(1);

            // NULL must be rejected explicitly: SQL CHECK accepts an unknown result.
            assertThatThrownBy(() -> jdbc.sql("""
                    UPDATE notification_events SET comment_id=NULL WHERE id=:id
                    """).param("id", commentEvent).update())
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("notification_events_target_check");
            assertThatThrownBy(() -> jdbc.sql("""
                    UPDATE notification_events SET post_type=NULL WHERE id=:id
                    """).param("id", commentEvent).update())
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("notification_events_target_check");
            assertThatThrownBy(() -> jdbc.sql("""
                    UPDATE notification_events SET source_id=31 WHERE id=:id
                    """).param("id", commentEvent).update())
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("notification_events_target_check");
            assertThatThrownBy(() -> jdbc.sql("""
                    UPDATE notifications SET comment_id=NULL WHERE event_id=:event
                    """).param("event", commentEvent).update())
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("notifications_target_check");
            assertThatThrownBy(() -> jdbc.sql("""
                    UPDATE notifications SET post_type=NULL WHERE event_id=:event
                    """).param("event", commentEvent).update())
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("notifications_target_check");

            // Existing chat rows still require their chat target after relaxing NOT NULL.
            assertThatThrownBy(() -> jdbc.sql("""
                    UPDATE notification_events SET room_id=NULL WHERE id=:id
                    """).param("id", event).update())
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("notification_events_target_check");
            assertThatThrownBy(() -> jdbc.sql("""
                    UPDATE notifications SET message_id=NULL WHERE event_id=:event
                    """).param("event", event).update())
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("notifications_target_check");

            bootstrap.notificationSchemaReady(source, emf);
            assertThat(jdbc.sql("SELECT count(*) FROM notifications")
                    .query(Long.class).single()).isEqualTo(2);
        } finally {
            JdbcClient.create(admin).sql("DROP SCHEMA " + schema + " CASCADE").update();
        }
    }
}
