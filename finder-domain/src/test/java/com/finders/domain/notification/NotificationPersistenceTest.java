package com.finders.domain.notification;

import com.finders.common.enums.*;
import com.finders.common.dto.lostitem.LostItemCommentCreateRequest;
import com.finders.common.dto.founditem.FoundItemCommentCreateRequest;
import com.finders.domain.lostitem.domain.LostItem;
import com.finders.domain.lostitem.repository.LostItemRepository;
import com.finders.domain.lostitem.service.LostItemCommentService;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.founditem.service.FoundItemCommentService;
import com.finders.domain.block.UserBlockService;
import com.finders.domain.chat.*;
import com.finders.domain.embedding.domain.ItemEmbedding;
import com.finders.domain.embedding.domain.ItemFeaturesChangedEvent;
import com.finders.domain.match.service.ItemMatchCalculator;
import com.finders.domain.match.service.ItemMatchCalculator.NotificationCandidate;
import org.springframework.context.ApplicationEventPublisher;
import tools.jackson.databind.json.JsonMapper;
import com.finders.domain.notification.NotificationWork.*;
import com.finders.domain.push.domain.*;
import com.finders.domain.push.repository.PushDeviceRepository;
import com.finders.domain.push.service.PushTargets;
import com.finders.domain.user.domain.*;
import com.finders.domain.user.repository.UserRepository;
import com.finders.domain.user.service.UserWithdrawalService;
import com.finders.external.push.FcmPushSender;
import jakarta.persistence.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.security.access.AccessDeniedException;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Opt-in dedicated disposable PostgreSQL only: creates/drops tables and never loads .env. */
@EnabledIfEnvironmentVariable(named = "NOTIFICATION_TEST_JDBC_URL", matches = ".+")
@SpringJUnitConfig(NotificationPersistenceTest.Config.class)
class NotificationPersistenceTest {
    @Configuration
    @EnableTransactionManagement
    @EnableJpaAuditing
    @EnableJpaRepositories(basePackageClasses = {UserRepository.class, ChatRoomRepository.class, PushDeviceRepository.class,
            LostItemRepository.class, FoundItemRepository.class,
            com.finders.domain.user.repository.WithdrawalCleanupRepository.class,
            com.finders.domain.block.UserBlockRepository.class})
    @Import({NotificationStore.class, ChatNotificationRecorder.class, ChatService.class,
            PushTargets.class, NotificationInbox.class, NotificationSettingsStore.class, UserWithdrawalService.class,
            CommentNotificationRecorder.class, MatchNotificationRecorder.class, LostItemCommentService.class, FoundItemCommentService.class})
    static class Config {
        @Bean DataSource dataSource() {
            String base = System.getenv("NOTIFICATION_TEST_JDBC_URL");
            String schema = "notification_it_" + UUID.randomUUID().toString().replace("-", "");
            var admin = new DriverManagerDataSource(base, "postgres", "");
            JdbcClient.create(admin).sql("CREATE SCHEMA " + schema).update();
            return new DriverManagerDataSource(base + (base.contains("?") ? "&" : "?")
                    + "currentSchema=" + schema, "postgres", "");
        }
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(source);
            factory.setPackagesToScan("com.finders.domain.user.domain", "com.finders.domain.chat",
                    "com.finders.domain.push.domain", "com.finders.domain.block",
                    "com.finders.domain.lostitem.domain", "com.finders.domain.founditem.domain");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop",
                    "hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl"));
            return factory;
        }
        @Bean JpaTransactionManager transactionManager(EntityManagerFactory emf) { return new JpaTransactionManager(emf); }
        @Bean ItemMatchCalculator calculator() { return mock(ItemMatchCalculator.class); }
        @Bean JsonMapper json() { return JsonMapper.builder().build(); }
        @Bean JdbcClient jdbcClient(DataSource source) { return JdbcClient.create(source); }
        @Bean UserBlockService blocks() { return mock(UserBlockService.class); }
        @Bean ChatPostLookup posts() { return mock(ChatPostLookup.class); }
        @Bean String queueSchema(DataSource source, EntityManagerFactory emf) throws Exception {
            try (var connection = source.getConnection(); var sql = connection.createStatement()) {
                sql.execute("""
                        CREATE TABLE item_search_documents (
                            item_type text, item_id bigint, source_generation bigint,
                            feature_refresh_token uuid, active boolean, notify_matches boolean, PRIMARY KEY(item_type,item_id)
                        )
                        """);
                sql.execute(Files.readString(Path.of(
                        "../finder-app/src/main/resources/db/notification-migration/V1__durable_chat_notifications.sql")));
                sql.execute(Files.readString(Path.of(
                        "../finder-app/src/main/resources/db/notification-migration/V2__inbox_and_chat_delivery_policy.sql")));
                sql.execute(Files.readString(Path.of(
                        "../finder-app/src/main/resources/db/notification-migration/V3__remove_chat_push_interval.sql")));
                sql.execute(Files.readString(Path.of(
                        "../finder-app/src/main/resources/db/notification-migration/V4__comment_notifications.sql")));
                sql.execute(Files.readString(Path.of(
                        "../finder-app/src/main/resources/db/notification-migration/V5__similar_item_notifications.sql")));
            }
            return "ready";
        }
    }

    @Autowired LostItemCommentService lostComments;
    @Autowired FoundItemCommentService foundComments;
    @Autowired NotificationStore store;
    @Autowired ItemMatchCalculator calculator;
    @Autowired ApplicationEventPublisher events;
    @Autowired NotificationInbox inbox;
    @Autowired NotificationSettingsStore settings;
    @Autowired ChatService chats;
    @Autowired ChatMessageRepository messages;
    @Autowired PushTargets targets;
    @Autowired UserBlockService blocks;
    @Autowired UserWithdrawalService withdrawals;
    @Autowired PushDeviceRepository devices;
    @Autowired JpaTransactionManager manager;
    @Autowired JdbcClient jdbc;
    @PersistenceContext EntityManager em;
    private Long senderId;
    private Long recipientId;
    private Long roomId;

    @BeforeEach void prepare() {
        jdbc.sql("TRUNCATE notification_events CASCADE").update();
        jdbc.sql("TRUNCATE notification_match_refreshes,item_search_documents").update();
        reset(calculator);
        jdbc.sql("DELETE FROM lost_item_comments").update();
        jdbc.sql("DELETE FROM found_item_comments").update();
        jdbc.sql("DELETE FROM lost_items").update();
        jdbc.sql("DELETE FROM found_items").update();
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            em.createQuery("delete from UserBlock").executeUpdate();
            em.createQuery("delete from PushDevice").executeUpdate();
            em.createQuery("delete from ChatMessage").executeUpdate();
            em.createQuery("delete from ChatRoom").executeUpdate();
            em.createQuery("delete from User").executeUpdate();
            User a = User.builder().email("a@konkuk.ac.kr").name("A").password("test-only").role(UserRole.USER).build();
            User b = User.builder().email("b@konkuk.ac.kr").name("B").password("test-only").role(UserRole.USER).build();
            em.persist(a); em.persist(b);
            senderId = a.getId(); recipientId = b.getId();
            ChatRoom room = new ChatRoom(senderId, recipientId);
            em.persist(room); roomId = room.getId();
            em.persist(new PushDevice(b, PushPlatform.ANDROID, "test-fid"));
        });
        reset(blocks);
    }

    private ChatService.MessageView send() { return chats.send(roomId, "a@konkuk.ac.kr", "hello"); }
    private Event materialize() {
        send();
        Event event = store.claimEvent(5, 300).orElseThrow();
        assertThat(store.materialize(event)).isTrue();
        return event;
    }
    private long count(String table) { return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single(); }
    private String state(String table, UUID id) {
        return jdbc.sql("SELECT status FROM " + table + " WHERE id=:id").param("id", id).query(String.class).single();
    }
    private void expire(String table, UUID id) {
        jdbc.sql("UPDATE " + table + " SET lease_until=now()-interval '1 second' WHERE id=:id").param("id", id).update();
    }
    private void due(String table, UUID id) {
        jdbc.sql("UPDATE " + table + " SET next_attempt_at=now()-interval '1 second' WHERE id=:id").param("id", id).update();
    }

    @ParameterizedTest
    @EnumSource(PostType.class)
    void commentMaterializationPreservesTargetAndCreatesDelivery(PostType postType) {
        long postId = createPost(postType);
        long commentId = createComment(postType, postId, "a@konkuk.ac.kr");
        UUID eventId = jdbc.sql("SELECT id FROM notification_events").query(UUID.class).single();

        Event event = store.claimEvent(5, 300).orElseThrow();
        assertThat(event.id()).isEqualTo(eventId);
        assertThat(event.kind()).isEqualTo(NotificationKind.COMMENT);
        assertThat(event.postType()).isEqualTo(postType);
        assertThat(event.postId()).isEqualTo(postId);
        assertThat(event.commentId()).isEqualTo(commentId);
        assertThat(event.roomId()).isNull();
        assertThat(event.messageId()).isNull();

        new TransactionTemplate(manager).executeWithoutResult(status -> store.appendComment(
                new CommentCreated(postType, postId, commentId, senderId, recipientId, "hello")));
        assertThat(count("notification_events")).isEqualTo(1);
        assertThat(store.materialize(event)).isTrue();
        assertThat(store.materialize(event)).isFalse();
        assertThat(state("notification_events", eventId)).isEqualTo("DONE");
        assertThat(count("notifications")).isEqualTo(1);
        assertThat(count("notification_deliveries")).isEqualTo(1);
        UUID notificationId = jdbc.sql("""
                SELECT id FROM notifications
                WHERE event_id=:event AND read_at IS NULL AND sequence>0
                  AND title='A · test post' AND body='hello'
                  AND created_at=(SELECT created_at FROM notification_events WHERE id=:event)
                """).param("event", eventId).query(UUID.class).single();

        Delivery delivery = store.claimDelivery(3, 300).orElseThrow();
        assertThat(delivery.notificationId()).isEqualTo(notificationId);
        assertThat(delivery.kind()).isEqualTo(NotificationKind.COMMENT);
        assertThat(delivery.postType()).isEqualTo(postType);
        assertThat(delivery.postId()).isEqualTo(postId);
        assertThat(delivery.commentId()).isEqualTo(commentId);
        assertThat(delivery.roomId()).isNull();
        assertThat(delivery.messageId()).isNull();
        assertThat(store.authorizeCommentDelivery(delivery)).isTrue();
        var item = inbox.page(recipientId, null, null, 20).items().getFirst();
        assertThat(item.type()).isEqualTo("COMMENT");
        assertThat(item.postType()).isEqualTo(postType);
        assertThat(item.postId()).isEqualTo(postId);
        assertThat(item.commentId()).isEqualTo(commentId);
        assertThat(item.roomId()).isNull();
        assertThat(inbox.readOne(senderId, item.id())).isFalse();
        assertThat(inbox.readOne(recipientId, item.id())).isTrue();
        assertThat(store.authorizeCommentDelivery(delivery)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(PostType.class)
    void ownCommentAndRollbackDoNotCreateNotificationEvents(PostType type) {
        long post = createPost(type);
        createComment(type, post, "b@konkuk.ac.kr");
        assertThat(count("notification_events")).isZero();
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            createComment(type, post, "a@konkuk.ac.kr");
            status.setRollbackOnly();
        });
        assertThat(count("notification_events")).isZero();
        String table = type == PostType.LOST ? "lost_item_comments" : "found_item_comments";
        assertThat(count(table)).isEqualTo(1);

        jdbc.sql("""
                CREATE FUNCTION reject_comment_event() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN RAISE EXCEPTION 'test recording failure'; END $$;
                """).update();
        jdbc.sql("""
                CREATE TRIGGER reject_comment_event BEFORE INSERT ON notification_events
                FOR EACH ROW EXECUTE FUNCTION reject_comment_event()
                """).update();
        try {
            assertThatThrownBy(() -> createComment(type, post, "a@konkuk.ac.kr"))
                    .isInstanceOf(RuntimeException.class);
            assertThat(count(table)).isEqualTo(1);
            assertThat(count("notification_events")).isZero();
        } finally {
            jdbc.sql("DROP TRIGGER reject_comment_event ON notification_events").update();
            jdbc.sql("DROP FUNCTION reject_comment_event()").update();
        }
    }

    @ParameterizedTest
    @EnumSource(PostType.class)
    void mixedInboxKeepsCommentsSeparateAndReadBoundaries(PostType type) {
        long post = createPost(type);
        createComment(type, post, "a@konkuk.ac.kr");
        store.materialize(store.claimEvent(5, 300).orElseThrow());
        createComment(type, post, "a@konkuk.ac.kr");
        store.materialize(store.claimEvent(5, 300).orElseThrow());
        send();
        store.materialize(store.claimEvent(5, 300).orElseThrow());
        send();
        store.materialize(store.claimEvent(5, 300).orElseThrow());
        assertThat(inbox.unreadCount(recipientId)).isEqualTo(3);
        var first = inbox.page(recipientId, null, null, 1);
        assertThat(first.items()).hasSize(1);
        assertThat(first.items().getFirst().type()).isEqualTo("CHAT");
        assertThat(first.items().getFirst().unreadMessages()).isEqualTo(2);
        var second = inbox.page(recipientId, first.snapshotSequence(), first.nextBeforeSequence(), 1);
        var third = inbox.page(recipientId, first.snapshotSequence(), second.nextBeforeSequence(), 1);
        assertThat(second.items().getFirst().type()).isEqualTo("COMMENT");
        assertThat(third.items().getFirst().type()).isEqualTo("COMMENT");
        assertThat(second.items().getFirst().id()).isNotEqualTo(third.items().getFirst().id());
        assertThat(inbox.readOne(recipientId, second.items().getFirst().id())).isTrue();
        assertThat(inbox.unreadCount(recipientId)).isEqualTo(2);
        createComment(type, post, "a@konkuk.ac.kr");
        store.materialize(store.claimEvent(5, 300).orElseThrow());
        assertThat(inbox.readThrough(recipientId, roomId, first.snapshotSequence())).isEqualTo(2);
        assertThat(inbox.unreadCount(recipientId)).isEqualTo(2);
        assertThat(inbox.readThrough(recipientId, null, first.snapshotSequence())).isEqualTo(1);
        assertThat(inbox.unreadCount(recipientId)).isEqualTo(1);
        assertThat(inbox.unreadCount(senderId)).isZero();
    }

    @ParameterizedTest
    @EnumSource(PostType.class)
    void deletedCommentCancelsPendingEventAndHidesExistingNotification(PostType type) {
        long post = createPost(type);
        long first = createComment(type, post, "a@konkuk.ac.kr");
        Event pending = store.claimEvent(5, 300).orElseThrow();
        deleteComment(type, post, first);
        assertThat(store.materialize(pending)).isTrue();
        assertThat(state("notification_events", pending.id())).isEqualTo("CANCELLED");
        assertThat(count("notifications")).isZero();

        long second = createComment(type, post, "a@konkuk.ac.kr");
        store.materialize(store.claimEvent(5, 300).orElseThrow());
        Delivery delivery = store.claimDelivery(3, 300).orElseThrow();
        assertThat(store.authorizeCommentDelivery(delivery)).isTrue();
        UUID id = inbox.page(recipientId, null, null, 20).items().getFirst().id();
        deleteComment(type, post, second);
        assertThat(store.authorizeCommentDelivery(delivery)).isFalse();
        assertThat(inbox.page(recipientId, null, null, 20).items()).isEmpty();
        assertThat(inbox.unreadCount(recipientId)).isZero();
        assertThat(inbox.readOne(recipientId, id)).isFalse();
    }

    private void deleteComment(PostType type, long post, long comment) {
        if (type == PostType.LOST) lostComments.delete("a@konkuk.ac.kr", post, comment);
        else foundComments.delete("a@konkuk.ac.kr", post, comment);
    }

    @ParameterizedTest
    @EnumSource(PostType.class)
    void disabledCommentPushStillStoresInboxAndBlockedCommentsStayHidden(PostType type) {
        long post = createPost(type);
        settings.patch(recipientId, new NotificationPreferences.Patch(null, false, null, null, null));
        createComment(type, post, "a@konkuk.ac.kr");
        var push = mock(FcmPushSender.class);
        var worker = new NotificationWorker(store, messages, targets, blocks, () -> push,
                new NotificationWorker.Options(20, 300, 5, 3), settings, (user, room) -> {
                    throw new AssertionError("Comments must not check chat presence");
                });
        worker.processEvents();
        worker.processDeliveries();
        assertThat(inbox.unreadCount(recipientId)).isEqualTo(1);
        assertThat(jdbc.sql("SELECT status FROM notification_deliveries").query(String.class).single())
                .isEqualTo("CANCELLED");
        verifyNoInteractions(push);

        new TransactionTemplate(manager).executeWithoutResult(status ->
                em.persist(new com.finders.domain.block.UserBlock(recipientId, senderId)));
        assertThat(inbox.page(recipientId, null, null, 20).items()).isEmpty();
        assertThat(inbox.unreadCount(recipientId)).isZero();
        doThrow(new AccessDeniedException("blocked"))
                .when(blocks).requireCommunicationAllowed(senderId, recipientId);
        createComment(type, post, "a@konkuk.ac.kr");
        worker.processEvents();
        assertThat(count("notifications")).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM notification_events WHERE status='CANCELLED'")
                .query(Long.class).single()).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(PostType.class)
    void commentServiceThroughWorkerSendsToBothRegisteredPlatforms(PostType type) {
        new TransactionTemplate(manager).executeWithoutResult(status ->
                em.persist(new PushDevice(em.getReference(User.class, recipientId), PushPlatform.IOS, "ios-fid")));
        long post = createPost(type);
        long comment = createComment(type, post, "a@konkuk.ac.kr");
        var push = mock(FcmPushSender.class);
        when(push.sendComment(anyString(), anyString(), anyLong(), anyLong(), anyString(), anyString()))
                .thenReturn(FcmPushSender.SendResult.SENT);
        when(push.sendIosComment(anyString(), anyString(), anyLong(), anyLong(), anyString(), anyString()))
                .thenReturn(FcmPushSender.SendResult.SENT);
        var worker = new NotificationWorker(store, messages, targets, blocks, () -> push,
                new NotificationWorker.Options(20, 300, 5, 3), settings, (user, room) -> false);
        worker.processEvents();
        worker.processDeliveries();
        verify(push).sendComment("test-fid", type.name(), post, comment, "A · test post", "hello");
        verify(push).sendIosComment("ios-fid", type.name(), post, comment, "A · test post", "hello");
        assertThat(jdbc.sql("SELECT count(*) FROM notification_deliveries WHERE status='SENT'")
                .query(Long.class).single()).isEqualTo(2);
        assertThat(inbox.unreadCount(recipientId)).isEqualTo(1);
        worker.processEvents();
        worker.processDeliveries();
        verifyNoMoreInteractions(push);
    }

    @ParameterizedTest
    @EnumSource(PostType.class)
    void matchRefreshGroupsPairsAndNeverReplaysQuietHoursOrReverseMatches(PostType sourceType) {
        PostType ownType = sourceType == PostType.FOUND ? PostType.LOST : PostType.FOUND;
        long source = createPost(sourceType, senderId);
        long first = createPost(ownType);
        long second = createPost(ownType);
        long belowThreshold = createPost(ownType);
        long self = createPost(ownType, senderId);
        ItemFeaturesChangedEvent event = refresh(sourceType, source);
        when(calculator.calculateNotificationCandidates(event.key())).thenReturn(List.of(
                new NotificationCandidate(first, 0.60), new NotificationCandidate(second, 0.50),
                new NotificationCandidate(belowThreshold, 0.49), new NotificationCandidate(self, 0.90)));
        java.time.LocalTime now = java.time.LocalTime.now(java.time.ZoneOffset.UTC).withNano(0);
        settings.patch(recipientId, new NotificationPreferences.Patch(null, null, null, null,
                new NotificationPreferences.QuietPatch(true, now.minusHours(1), now.plusHours(1), "UTC")));

        jdbc.sql("UPDATE item_search_documents SET notify_matches=false").update();
        events.publishEvent(event);
        jdbc.sql("UPDATE item_search_documents SET notify_matches=true").update();
        events.publishEvent(new ItemFeaturesChangedEvent(event.key(), 0, event.refreshToken()));
        assertThat(inbox.unreadCount(recipientId)).isZero();
        events.publishEvent(event);
        var item = inbox.page(recipientId, null, null, 20).items().getFirst();
        assertThat(item.type()).isEqualTo("MATCH");
        assertThat(item.postType()).isEqualTo(sourceType);
        assertThat(item.postId()).isEqualTo(source);
        assertThat(item.ownPostType()).isEqualTo(ownType);
        assertThat(item.ownPostIds()).containsExactly(first, second);
        assertThat(item.body()).contains("2건");
        assertThat(inbox.unreadCount(recipientId)).isEqualTo(1);
        assertThat(inbox.unreadCount(senderId)).isZero();

        var push = mock(FcmPushSender.class);
        var worker = new NotificationWorker(store, messages, targets, blocks, () -> push,
                new NotificationWorker.Options(20, 300, 5, 3), settings, (user, room) -> false);
        worker.processDeliveries();
        verifyNoInteractions(push);
        assertThat(jdbc.sql("SELECT status FROM notification_deliveries").query(String.class).single())
                .isEqualTo("CANCELLED");

        settings.patch(recipientId, new NotificationPreferences.Patch(null, null, null, new java.math.BigDecimal("0.45"),
                new NotificationPreferences.QuietPatch(false, null, null, null)));
        events.publishEvent(event);
        verify(calculator, times(1)).calculateNotificationCandidates(event.key());
        assertThat(count("notification_match_pairs")).isEqualTo(2);
        var reverse = refresh(ownType, first);
        when(calculator.calculateNotificationCandidates(reverse.key()))
                .thenReturn(List.of(new NotificationCandidate(source, 0.99)));
        events.publishEvent(reverse);
        assertThat(count("notifications")).isEqualTo(1);

        when(push.sendMatch(anyString(), anyBoolean(), anyString(), anyLong(), anyString(), anyLong(),
                anyInt(), anyString(), anyString())).thenReturn(FcmPushSender.SendResult.SENT);
        events.publishEvent(refresh(sourceType, source));
        worker.processDeliveries();
        verify(push).sendMatch(eq("test-fid"), eq(false), eq(sourceType.name()), eq(source),
                eq(ownType.name()), eq(belowThreshold), eq(1), anyString(), anyString());
        assertThat(count("notification_match_pairs")).isEqualTo(3);
        assertThat(inbox.readOne(recipientId, item.id())).isTrue();
        assertThat(inbox.unreadCount(recipientId)).isEqualTo(1);
    }

    private ItemFeaturesChangedEvent refresh(PostType type, long id) {
        UUID token = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO item_search_documents VALUES (:type,:id,1,:token,true,true)
                ON CONFLICT (item_type,item_id) DO UPDATE SET feature_refresh_token=excluded.feature_refresh_token
                """).param("type", type.name()).param("id", id).param("token", token).update();
        return new ItemFeaturesChangedEvent(new ItemEmbedding.Key(ItemEmbedding.ItemType.valueOf(type.name()), id),
                1, token);
    }

    private long createPost(PostType type) {
        return createPost(type, recipientId);
    }

    private long createPost(PostType type, long ownerId) {
        return new TransactionTemplate(manager).execute(status -> {
            User owner = em.getReference(User.class, ownerId);
            if (type == PostType.LOST) {
                var post = LostItem.builder().user(owner).title("test post").kind("test").content("body")
                        .itemStatus(ItemStatus.SEARCHING).build();
                em.persist(post);
                return post.getId();
            }
            var post = FoundItem.builder().user(owner).title("test post").kind("test").content("body")
                    .imageUrl("/test.png").itemStatus(ItemStatus.SEARCHING)
                    .locationType(FoundLocationType.OUTDOOR).latitude(37.0).longitude(127.0).build();
            em.persist(post);
            return post.getId();
        });
    }

    private long createComment(PostType type, long post, String email) {
        if (type == PostType.LOST) {
            var request = new LostItemCommentCreateRequest();
            ReflectionTestUtils.setField(request, "content", "hello");
            return lostComments.create(email, post, request).getId();
        }
        var request = new FoundItemCommentCreateRequest();
        ReflectionTestUtils.setField(request, "content", "hello");
        return foundComments.create(email, post, request).getId();
    }

    @Test void chatAndOutboxCommitTogetherAndDuplicateEventDoesNotDuplicateInbox() {
        var message = send();
        assertThat(count("chat_messages")).isEqualTo(1);
        assertThat(count("notification_events")).isEqualTo(1);
        new TransactionTemplate(manager).executeWithoutResult(status -> store.appendChat(
                new ChatMessageSent(message.id(), roomId, senderId, recipientId, "hello", 1L)));
        assertThat(count("notification_events")).isEqualTo(1);
        Event event = store.claimEvent(5, 300).orElseThrow();
        assertThat(store.materialize(event)).isTrue();
        assertThat(store.materialize(event)).isFalse();
        assertThat(count("notifications")).isEqualTo(1);
        assertThat(count("notification_deliveries")).isEqualTo(1);
    }

    @Test void rollbackLeavesNeitherChatNorOutbox() {
        new TransactionTemplate(manager).executeWithoutResult(status -> { send(); status.setRollbackOnly(); });
        assertThat(count("chat_messages")).isZero();
        assertThat(count("notification_events")).isZero();
    }

    @Test void cannotRecordOutsideSourceTransaction() {
        assertThatThrownBy(() -> store.appendChat(new ChatMessageSent(1L, roomId, senderId, recipientId, "hello", 1L)))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
    }

    @Test void recordingFailureRollsBackOriginalMessage() {
        trigger("notification_events");
        try {
            assertThatThrownBy(this::send).isInstanceOf(RuntimeException.class);
            assertThat(count("chat_messages")).isZero();
            assertThat(count("notification_events")).isZero();
        } finally { untrigger("notification_events"); }
    }

    @Test void inboxAndDeliveryCreationAreAtomicWhileOriginalChatSurvivesFailure() {
        send();
        Event event = store.claimEvent(5, 300).orElseThrow();
        trigger("notification_deliveries");
        try {
            assertThatThrownBy(() -> store.materialize(event)).isInstanceOf(RuntimeException.class);
            assertThat(count("notifications")).isZero();
            assertThat(count("notification_deliveries")).isZero();
            assertThat(state("notification_events", event.id())).isEqualTo("PROCESSING");
            store.failEvent(event, 5);
            assertThat(state("notification_events", event.id())).isEqualTo("RETRY");
            assertThat(count("chat_messages")).isEqualTo(1);
        } finally { untrigger("notification_deliveries"); }
    }

    @Test void workerCannotSeeUncommittedSourceEvent() throws Exception {
        var published = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = Executors.newSingleThreadExecutor()) {
            var future = pool.submit(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
                send(); published.countDown();
                try { if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("timeout"); }
                catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw new IllegalStateException(failure); }
            }));
            try {
                assertThat(published.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(store.claimEvent(5, 300)).isEmpty();
            } finally { release.countDown(); }
            future.get(10, TimeUnit.SECONDS);
        }
        assertThat(store.claimEvent(5, 300)).isPresent();
    }

    @Test void concurrentWorkersClaimDifferentEventsAndDeliveries() throws Exception {
        send(); send();
        var events = concurrent(() -> store.claimEvent(5, 300).orElseThrow());
        assertThat(events).extracting(Event::id).doesNotHaveDuplicates();
        events.forEach(store::materialize);
        var deliveries = concurrent(() -> store.claimDelivery(3, 300).orElseThrow());
        assertThat(deliveries).extracting(Delivery::id).doesNotHaveDuplicates();
    }

    @Test void rowLockedByOneWorkerIsSkippedWithoutBlockingAnother() throws Exception {
        send(); send();
        UUID lockedId = jdbc.sql("SELECT id FROM notification_events ORDER BY id LIMIT 1").query(UUID.class).single();
        try (var pool = Executors.newSingleThreadExecutor()) {
            new TransactionTemplate(manager).executeWithoutResult(status -> {
                jdbc.sql("SELECT id FROM notification_events WHERE id=:id FOR UPDATE")
                        .param("id", lockedId).query(UUID.class).single();
                try {
                    Event other = pool.submit(() -> store.claimEvent(5, 300).orElseThrow()).get(5, TimeUnit.SECONDS);
                    assertThat(other.id()).isNotEqualTo(lockedId);
                    assertThat(store.materialize(other)).isTrue();
                } catch (Exception failure) { throw new IllegalStateException(failure); }
            });
        }
        assertThat(store.materialize(store.claimEvent(5, 300).orElseThrow())).isTrue();
        assertThat(count("notifications")).isEqualTo(2);
    }

    @Test void staleEventLeaseCannotCreateInboxOrOverwriteNewOwner() {
        send();
        Event old = store.claimEvent(5, 300).orElseThrow();
        expire("notification_events", old.id());
        Event current = store.claimEvent(5, 300).orElseThrow();
        assertThat(current.leaseToken()).isNotEqualTo(old.leaseToken());
        assertThat(store.materialize(old)).isFalse();
        store.failEvent(old, 5);
        assertThat(state("notification_events", old.id())).isEqualTo("PROCESSING");
        assertThat(store.materialize(current)).isTrue();
        assertThat(count("notifications")).isEqualTo(1);
    }

    @Test void restartRecoversEventAndUnacknowledgedDeliveryUsingNewWorkerInstance() {
        send();
        Event abandoned = store.claimEvent(5, 300).orElseThrow();
        expire("notification_events", abandoned.id());
        var sender = mock(FcmPushSender.class);
        when(sender.sendChat(anyString(), anyLong(), anyLong(), anyLong(), anyString(), anyString())).thenReturn(FcmPushSender.SendResult.SENT);
        var restarted = new NotificationWorker(store, messages, targets, blocks, () -> sender,
                new NotificationWorker.Options(20, 300, 5, 3), settings, (user, room) -> false);
        restarted.processEvents();
        Delivery inFlight = store.claimDelivery(3, 300).orElseThrow();
        expire("notification_deliveries", inFlight.id());
        restarted.processDeliveries();
        assertThat(state("notification_deliveries", inFlight.id())).isEqualTo("SENT");
        assertThat(count("notifications")).isEqualTo(1);
        verify(sender).sendChat("test-fid", recipientId, roomId, inFlight.messageId(), "A · 이전 채팅", "hello");
    }

    @Test void staleDeliveryCannotAcknowledgeOrDeleteDeviceAndReregistrationSurvives() {
        materialize();
        Delivery old = store.claimDelivery(3, 300).orElseThrow();
        expire("notification_deliveries", old.id());
        Delivery current = store.claimDelivery(3, 300).orElseThrow();
        assertThat(store.finishDelivery(old, Outcome.UNREGISTERED)).isFalse();
        assertThat(devices.existsById(old.deviceId())).isTrue();
        new TransactionTemplate(manager).executeWithoutResult(status ->
                devices.upsert(recipientId, "ANDROID", "test-fid"));
        assertThat(store.finishDelivery(current, Outcome.UNREGISTERED)).isTrue();
        assertThat(devices.existsById(current.deviceId())).isTrue();
    }

    @Test void currentUnregisteredDeletesOnlyMatchingDevice() {
        materialize();
        Delivery job = store.claimDelivery(3, 300).orElseThrow();
        assertThat(store.finishDelivery(job, Outcome.UNREGISTERED)).isTrue();
        assertThat(devices.existsById(job.deviceId())).isFalse();
        assertThat(count("notifications")).isEqualTo(1);
    }

    @Test void retryDelayAndAttemptLimitArePersisted() {
        materialize();
        for (int attempt = 1; attempt <= 3; attempt++) {
            Delivery job = store.claimDelivery(3, 300).orElseThrow();
            assertThat(job.attempt()).isEqualTo(attempt);
            store.failDelivery(job, 3);
            assertThat(store.claimDelivery(3, 300)).isEmpty();
            if (attempt < 3) {
                assertThat(state("notification_deliveries", job.id())).isEqualTo("RETRY");
                due("notification_deliveries", job.id());
            } else assertThat(state("notification_deliveries", job.id())).isEqualTo("FAILED");
        }
        assertThat(count("notifications")).isEqualTo(1);
    }

    @Test void loweredAttemptLimitDoesNotStrandRetryRows() {
        materialize();
        Delivery job = store.claimDelivery(3, 300).orElseThrow();
        store.failDelivery(job, 3);
        store.expireExhausted(5, 1, 20);
        assertThat(state("notification_deliveries", job.id())).isEqualTo("FAILED");
    }

    @Test void crashOnFinalAttemptBecomesTerminalForBothQueues() {
        send();
        Event event = store.claimEvent(1, 300).orElseThrow();
        expire("notification_events", event.id());
        store.expireExhausted(1, 1, 20);
        assertThat(state("notification_events", event.id())).isEqualTo("FAILED");
        materialize();
        Delivery job = store.claimDelivery(1, 300).orElseThrow();
        expire("notification_deliveries", job.id());
        store.expireExhausted(5, 1, 20);
        assertThat(state("notification_deliveries", job.id())).isEqualTo("FAILED");
    }

    @Test void noRegisteredDeviceStillCreatesInbox() {
        devices.deleteAll();
        materialize();
        assertThat(count("notifications")).isEqualTo(1);
        assertThat(count("notification_deliveries")).isZero();
    }

    @Test void recipientWithdrawalCleansInboxAndPendingWork() {
        materialize();
        withdrawals.withdraw(recipientId);
        assertThat(count("notification_events")).isZero();
        assertThat(count("notifications")).isZero();
        assertThat(count("notification_deliveries")).isZero();
    }

    @Test void inboxGroupsUnreadMessagesAndReadSnapshotDoesNotConsumeNewMessages() {
        long first = send().id();
        Event older = store.claimEvent(5, 300).orElseThrow();
        long second = send().id();
        Event newer = store.claimEvent(5, 300).orElseThrow();
        store.materialize(newer);
        store.materialize(older);

        var page = inbox.page(recipientId, null, null, 20);
        assertThat(page.items()).hasSize(1);
        assertThat(page.items().getFirst().unreadMessages()).isEqualTo(2);
        assertThat(page.items().getFirst().messageId()).isEqualTo(second).isGreaterThan(first);
        assertThat(inbox.unreadCount(recipientId)).isEqualTo(1);
        assertThat(inbox.readOne(senderId, page.items().getFirst().id())).isFalse();
        assertThat(inbox.page(senderId, null, null, 20).items()).isEmpty();

        long third = send().id();
        store.materialize(store.claimEvent(5, 300).orElseThrow());
        assertThat(inbox.readThrough(recipientId, roomId, page.snapshotSequence())).isEqualTo(2);
        assertThat(inbox.unreadCount(recipientId)).isEqualTo(1);
        var updated = inbox.page(recipientId, null, null, 1);
        assertThat(updated.items().getFirst().messageId()).isEqualTo(third);
        assertThat(inbox.readOne(recipientId, updated.items().getFirst().id())).isTrue();
        assertThat(inbox.unreadCount(recipientId)).isZero();
        assertThat(inbox.page(recipientId, updated.snapshotSequence(), updated.nextBeforeSequence(), 1)
                .items().getFirst().messageId()).isEqualTo(first);
    }

    @Test void chatReadsBeforeAndAfterMaterializationPreventUnreadAndDelivery() {
        long first = send().id();
        chats.markRead(roomId, "b@konkuk.ac.kr", first);
        store.materialize(store.claimEvent(5, 300).orElseThrow());
        assertThat(inbox.unreadCount(recipientId)).isZero();
        assertThat(store.claimDelivery(3, 300)).isEmpty();

        Event second = materialize();
        assertThat(inbox.unreadCount(recipientId)).isEqualTo(1);
        chats.markRead(roomId, "b@konkuk.ac.kr", second.messageId());
        assertThat(inbox.unreadCount(recipientId)).isZero();
        assertThat(store.authorizeChatDelivery(store.claimDelivery(3, 300).orElseThrow())).isFalse();
    }

    @Test void successiveMessagesInTheSameRoomAreBothEligibleForPush() {
        materialize();
        materialize();
        Delivery first = store.claimDelivery(3, 300).orElseThrow();
        Delivery second = store.claimDelivery(3, 300).orElseThrow();
        assertThat(first.roomId()).isEqualTo(second.roomId());
        assertThat(first.messageId()).isNotEqualTo(second.messageId());
        assertThat(store.authorizeChatDelivery(first)).isTrue();
        store.finishDelivery(first, Outcome.SENT);
        assertThat(store.authorizeChatDelivery(second)).isTrue();
        assertThat(inbox.unreadCount(recipientId)).isEqualTo(1);
    }

    @Test void settingsPersistByUserAndValidatePartialChanges() {
        assertThat(settings.get(recipientId)).isEqualTo(NotificationPreferences.DEFAULTS);
        var patch = new NotificationPreferences.Patch(false, null, true, new java.math.BigDecimal("0.64"),
                new NotificationPreferences.QuietPatch(true, null, null, null));
        settings.patch(recipientId, patch);
        var actual = settings.get(recipientId);
        assertThat(actual.chatEnabled()).isFalse();
        assertThat(actual.commentEnabled()).isTrue();
        assertThat(actual.similarityThreshold()).isEqualByComparingTo("0.64");
        assertThat(actual.quietHours().includes(java.time.Instant.parse("2026-11-10T15:00:00Z"))).isTrue();
        assertThat(actual.quietHours().includes(java.time.Instant.parse("2026-11-10T23:00:00Z"))).isFalse();
        assertThat(settings.get(senderId)).isEqualTo(NotificationPreferences.DEFAULTS);
        assertThatThrownBy(() -> settings.patch(recipientId, new NotificationPreferences.Patch(
                null, null, null, new java.math.BigDecimal("0.641"), null))).isInstanceOf(IllegalArgumentException.class);
        assertThat(settings.get(recipientId)).isEqualTo(actual);
    }

    @Test void blockedAndHiddenRoomNotificationsAreNotVisibleOrCounted() {
        materialize();
        jdbc.sql("INSERT INTO user_blocks(blocker_id,blocked_id,created_at) VALUES (:user,:sender,now())")
                .param("user", recipientId).param("sender", senderId).update();
        assertThat(inbox.page(recipientId, null, null, 20).items()).isEmpty();
        assertThat(inbox.unreadCount(recipientId)).isZero();
        jdbc.sql("DELETE FROM user_blocks WHERE blocker_id=:user").param("user", recipientId).update();
        chats.leave(roomId, "b@konkuk.ac.kr");
        assertThat(inbox.unreadCount(recipientId)).isZero();
        assertThat(store.authorizeChatDelivery(store.claimDelivery(3, 300).orElseThrow())).isFalse();
    }

    private void trigger(String table) {
        jdbc.sql("""
                CREATE OR REPLACE FUNCTION fail_notification_test() RETURNS trigger LANGUAGE plpgsql AS
                $$ BEGIN RAISE EXCEPTION 'simulated queue write failure'; END $$
                """).update();
        jdbc.sql("CREATE TRIGGER fail_test BEFORE INSERT ON " + table
                + " FOR EACH ROW EXECUTE FUNCTION fail_notification_test()").update();
    }
    private void untrigger(String table) {
        jdbc.sql("DROP TRIGGER fail_test ON " + table).update();
        jdbc.sql("DROP FUNCTION fail_notification_test()").update();
    }
    private <T> List<T> concurrent(Callable<T> action) throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            Callable<T> task = () -> { start.await(); return action.call(); };
            var first = pool.submit(task);
            var second = pool.submit(task);
            start.countDown();
            return List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        }
    }
}
