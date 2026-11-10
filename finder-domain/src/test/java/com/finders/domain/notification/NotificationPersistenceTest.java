package com.finders.domain.notification;

import com.finders.domain.block.UserBlockService;
import com.finders.domain.chat.*;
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
    @EnableJpaRepositories(basePackageClasses = {UserRepository.class, ChatRoomRepository.class, PushDeviceRepository.class})
    @Import({NotificationStore.class, ChatNotificationRecorder.class, ChatService.class,
            PushTargets.class, NotificationInbox.class, NotificationSettingsStore.class, UserWithdrawalService.class})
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
                    "com.finders.domain.push.domain", "com.finders.domain.block");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop",
                    "hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl"));
            return factory;
        }
        @Bean JpaTransactionManager transactionManager(EntityManagerFactory emf) { return new JpaTransactionManager(emf); }
        @Bean JdbcClient jdbcClient(DataSource source) { return JdbcClient.create(source); }
        @Bean UserBlockService blocks() { return mock(UserBlockService.class); }
        @Bean ChatPostLookup posts() { return mock(ChatPostLookup.class); }
        @Bean String queueSchema(DataSource source, EntityManagerFactory emf) throws Exception {
            try (var connection = source.getConnection(); var sql = connection.createStatement()) {
                sql.execute(Files.readString(Path.of(
                        "../finder-app/src/main/resources/db/notification-migration/V1__durable_chat_notifications.sql")));
                sql.execute(Files.readString(Path.of(
                        "../finder-app/src/main/resources/db/notification-migration/V2__inbox_and_chat_delivery_policy.sql")));
                sql.execute(Files.readString(Path.of(
                        "../finder-app/src/main/resources/db/notification-migration/V3__remove_chat_push_interval.sql")));
            }
            return "ready";
        }
    }

    @Autowired NotificationStore store;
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
        when(sender.sendChat(anyString(), anyLong(), anyLong(), anyString(), anyString())).thenReturn(FcmPushSender.SendResult.SENT);
        var restarted = new NotificationWorker(store, messages, targets, blocks, () -> sender,
                new NotificationWorker.Options(20, 300, 5, 3), settings, (user, room) -> false);
        restarted.processEvents();
        Delivery inFlight = store.claimDelivery(3, 300).orElseThrow();
        expire("notification_deliveries", inFlight.id());
        restarted.processDeliveries();
        assertThat(state("notification_deliveries", inFlight.id())).isEqualTo("SENT");
        assertThat(count("notifications")).isEqualTo(1);
        verify(sender).sendChat("test-fid", roomId, inFlight.messageId(), "A · 이전 채팅", "hello");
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
        withdrawals.withdraw("b@konkuk.ac.kr");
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
