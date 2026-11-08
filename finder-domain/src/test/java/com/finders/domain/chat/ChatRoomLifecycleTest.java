package com.finders.domain.chat;

import com.finders.domain.user.domain.User;
import com.finders.domain.user.domain.UserRole;
import com.finders.domain.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.test.util.ReflectionTestUtils;
import jakarta.persistence.EntityManagerFactory;
import javax.sql.DataSource;
import java.util.*;
import java.util.concurrent.*;
import java.time.temporal.ChronoUnit;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.finders.common.enums.ChatPostType.*;

@SpringJUnitConfig(ChatRoomLifecycleTest.Config.class)
class ChatRoomLifecycleTest {
    @Configuration
    @EnableTransactionManagement
    @EnableJpaAuditing
    @EnableJpaRepositories(basePackageClasses = {ChatRoomRepository.class, UserRepository.class})
    @Import(ChatService.class)
    static class Config {
        @Bean DataSource dataSource() {
            return new DriverManagerDataSource("jdbc:h2:mem:lifecycle-" + UUID.randomUUID()
                    + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
        }
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(source);
            factory.setPackagesToScan("com.finders.domain.chat", "com.finders.domain.user.domain", "com.finders.domain.block");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop"));
            return factory;
        }
        @Bean JpaTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }
        @Bean ChatPostLookup chatPostLookup() { return mock(ChatPostLookup.class); }
        @Bean com.finders.domain.block.UserBlockService userBlockService() {
            return mock(com.finders.domain.block.UserBlockService.class);
        }
    }
    @Autowired ChatService chats;
    @Autowired ChatRoomRepository rooms;
    @Autowired ChatMessageRepository messages;
    @Autowired UserRepository users;
    @Autowired ChatPostLookup posts;
    Long a;
    Long b;
    @BeforeEach void prepare() {
        messages.deleteAll(); rooms.deleteAll(); users.deleteAll();
        a = user("a"); b = user("b");
        reset(posts);
        when(posts.require(any(), anyLong())).thenReturn(new ChatPostLookup.PostInfo(b, "게시물 제목"));
    }
    Long user(String email) {
        return users.save(User.builder().email(email).name(email).password("test-only")
                .role(UserRole.USER).build()).getId();
    }
    @Test void leaveReopenAndNewMessagePreserveHistoryAndReadState() {
        Long id = chats.create("a", b, FOUND, 1L).id();
        var old = chats.send(id, "b", "old");
        chats.markRead(id, "a", old.id());
        chats.leave(id, "a");
        chats.leave(id, "a");
        assertThatThrownBy(() -> chats.requireVisibleMember(id, "a"))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        chats.requireVisibleMember(id, "b");
        assertThat(chats.list("a", 0)).isEmpty();
        assertThat(chats.list("b", 0)).hasSize(1);
        assertThat(chats.history(id, "a", null, 50)).hasSize(1);
        chats.leave(id, "b");
        assertThat(chats.create("a", b, FOUND, 1L).id()).isEqualTo(id);
        chats.requireVisibleMember(id, "a");
        assertThat(chats.list("a", 0)).hasSize(1);
        assertThat(chats.list("b", 0)).isEmpty();
        chats.leave(id, "a");
        assertThat(chats.send(id, "b", "new").unreadCount()).isEqualTo(1);
        assertThat(chats.list("a", 0)).hasSize(1);
        assertThat(chats.list("b", 0)).hasSize(1);
        assertThat(chats.history(id, "a", null, 50))
                .extracting(ChatService.MessageView::unreadCount).containsExactly(1, 0);
        assertThat(chats.create("b", a, FOUND, 1L).id()).isEqualTo(id);
        assertThat(rooms.count()).isEqualTo(1);
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void simultaneousReverseCreationReusesOneRoom(boolean postBased) throws Exception {
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(6)) {
            var results = new ArrayList<Future<Long>>();
            for (int i = 0; i < 6; i++) {
                boolean reverse = i % 2 == 0;
                results.add(pool.submit(() -> { start.await();
                    return chats.create(reverse ? "b" : "a", reverse ? a : b,
                            postBased ? FOUND : null, postBased ? 1L : null).id(); }));
            }
            start.countDown();
            Set<Long> ids = new HashSet<>();
            for (var result : results) ids.add(result.get(20, TimeUnit.SECONDS));
            assertThat(ids).hasSize(1);
            assertThat(rooms.count()).isEqualTo(1);
        }
    }
    @Test void databaseAlsoRejectsReverseDuplicate() {
        chats.create("a", b, FOUND, 1L);
        assertThatThrownBy(() -> rooms.saveAndFlush(new ChatRoom(b, a, FOUND, 1L, "게시물 제목")))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    @Test void legacyRoomsArePreservedWithoutGuessingTheirPost() {
        var first = new ChatRoom(a, b);
        var second = new ChatRoom(b, a);
        for (var room : List.of(first, second)) {
            ReflectionTestUtils.setField(room, "participantLowId", null);
            ReflectionTestUtils.setField(room, "participantHighId", null);
            rooms.save(room);
        }
        chats.send(second.getId(), "a", "legacy history");
        assertThat(chats.create("b", a, FOUND, 1L).id()).isNotIn(first.getId(), second.getId());
        assertThat(rooms.count()).isEqualTo(3);
        assertThat(chats.history(second.getId(), "b", null, 50)).hasSize(1);
    }
    @Test void outsiderCannotLeaveAndInvalidMessageDoesNotUnhide() {
        user("outsider");
        Long id = chats.create("a", b, FOUND, 1L).id();
        assertThatThrownBy(() -> chats.leave(id, "outsider"))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        chats.leave(id, "a");
        assertThatThrownBy(() -> chats.send(id, "b", " ")).isInstanceOf(IllegalArgumentException.class);
        assertThat(chats.list("a", 0)).isEmpty();
    }

    @Test void samePairCanHaveSeparateRoomsPerPostAndPostType() {
        Long first = chats.create("a", b, FOUND, 1L).id();
        Long second = chats.create("a", b, FOUND, 2L).id();
        Long lost = chats.create("a", b, LOST, 1L).id();
        assertThat(Set.of(first, second, lost)).hasSize(3);
        assertThat(chats.create("b", a, FOUND, 1L).id()).isEqualTo(first);
        assertThat(chats.create("b", a, FOUND, 2L).id()).isEqualTo(second);
        assertThat(chats.create("b", a, LOST, 1L).id()).isEqualTo(lost);
    }

    @Test void oldAndroidRequestReusesLegacyRoomWithoutGuessingPost() {
        var legacy = rooms.save(new ChatRoom(a, b));
        var duplicate = rooms.save(new ChatRoom(b, a));
        chats.leave(legacy.getId(), "a");
        var reopened = chats.create("a", b, null, null);
        assertThat(reopened.id()).isEqualTo(legacy.getId());
        assertThat(reopened.postId()).isNull();
        assertThat(reopened.postType()).isNull();
        assertThat(chats.create("b", a, null, null).id()).isEqualTo(legacy.getId());
        assertThat(chats.create("a", b, FOUND, 1L).id()).isNotIn(legacy.getId(), duplicate.getId());
        assertThat(rooms.count()).isEqualTo(3);
        var sent = chats.send(legacy.getId(), "a", "기존 앱 메시지");
        assertThat(sent.content()).isEqualTo("기존 앱 메시지");
        assertThat(sent.postId()).isNull();
        assertThat(chats.history(legacy.getId(), "b", null, 50)).hasSize(1);
    }

    @Test void incompletePostReferenceIsRejectedInsteadOfSilentlyCreatingLegacyRoom() {
        assertThatThrownBy(() -> chats.create("a", b, FOUND, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> chats.create("a", b, null, 1L)).isInstanceOf(IllegalArgumentException.class);
        assertThat(rooms.count()).isZero();
        verifyNoInteractions(posts);
    }

    @Test void listUsesPostTitleAndLatestMessageAndMovesOlderRoomToTop() {
        Long older = chats.create("a", b, FOUND, 1L).id();
        Long newer = chats.create("a", b, FOUND, 2L).id();
        chats.send(newer, "a", "다른 게시물 대화");
        var sent = chats.send(older, "b", "가장 최근 메시지");
        when(posts.titles(anyList())).thenReturn(Map.of(new ChatPostLookup.Key(FOUND, 1L), "변경된 게시물 제목"));
        var list = chats.list("a", 0);
        assertThat(list).extracting(ChatService.RoomView::id).containsExactly(older, newer);
        var top = list.getFirst();
        assertThat(top.roomName()).isEqualTo("변경된 게시물 제목");
        assertThat(top.postTitle()).isEqualTo(top.roomName());
        assertThat(top.postId()).isEqualTo(1L);
        assertThat(top.postType()).isEqualTo(FOUND);
        assertThat(top.lastMessage()).isEqualTo(sent.content());
        // Instant.now() may have nanoseconds on CI; timestamp(6) rounds to microseconds on persistence.
        assertThat(top.lastMessageAt()).isCloseTo(sent.createdAt(), within(1, ChronoUnit.MICROS));
        assertThat(top.lastMessageAt()).isEqualTo(chats.history(older, "a", null, 50).getFirst().createdAt());
        assertThat(top.lastMessageSenderId()).isEqualTo(b);
        assertThat(top.lastMessageId()).isEqualTo(sent.id());
        assertThat(sent.postId()).isEqualTo(1L);
        assertThat(sent.postType()).isEqualTo(FOUND);
        assertThat(chats.history(older, "a", null, 50).getFirst().unreadCount()).isEqualTo(1);
    }

    @Test void emptyRoomHasTitleAndNoMessageAndUnrelatedUsersCannotCreatePostRoom() {
        var room = chats.create("a", b, FOUND, 1L);
        assertThat(room.roomName()).isEqualTo("게시물 제목");
        assertThat(room.lastMessage()).isNull();
        assertThat(room.lastMessageAt()).isNull();
        when(posts.require(FOUND, 2L)).thenReturn(new ChatPostLookup.PostInfo(999L, "다른 사람 게시물"));
        assertThatThrownBy(() -> chats.create("a", b, FOUND, 2L)).isInstanceOf(IllegalArgumentException.class);
        assertThat(rooms.count()).isEqualTo(1);
    }

    @Test void listTimestampPreservesMessageTimeAtDatabasePrecision() {
        Long roomId = chats.create("a", b, FOUND, 1L).id();
        var message = new ChatMessage(roomId, a, "나노초 정밀도 테스트");
        var originalTime = java.time.Instant.parse("2026-10-27T08:00:00.123456789Z");
        ReflectionTestUtils.setField(message, "createdAt", originalTime);
        messages.saveAndFlush(message);
        var room = rooms.findById(roomId).orElseThrow();
        room.recordMessage(message);
        rooms.saveAndFlush(room);

        var listed = chats.list("a", 0).getFirst();
        assertThat(listed.lastMessageId()).isEqualTo(message.getId());
        assertThat(listed.lastMessageAt()).isCloseTo(originalTime, within(1, ChronoUnit.MICROS));
        assertThat(listed.lastMessageAt()).isEqualTo(chats.history(roomId, "a", null, 50).getFirst().createdAt());
    }

    @Test void roomSummaryCountsOnlyUnreadIncomingMessagesAndDetailDoesNotRead() {
        Long id = chats.create("a", b, FOUND, 1L).id();
        assertThat(chats.detail(id, "a").unreadMessageCount()).isZero();
        assertThat(chats.detail(id, "a").otherUserName()).isEqualTo("b");
        var first = chats.send(id, "b", "first");
        chats.send(id, "a", "own message");
        var second = chats.send(id, "b", "second");
        assertThat(chats.list("a", 0).getFirst().unreadMessageCount()).isEqualTo(2);
        assertThat(chats.detail(id, "a").unreadMessageCount()).isEqualTo(2);
        assertThat(chats.detail(id, "b").otherUserName()).isEqualTo("a");
        assertThat(chats.detail(id, "b").unreadMessageCount()).isEqualTo(1);
        chats.markRead(id, "a", first.id());
        assertThat(chats.detail(id, "a").unreadMessageCount()).isEqualTo(1);
        chats.markRead(id, "a", second.id());
        assertThat(chats.list("a", 0).getFirst().unreadMessageCount()).isZero();
        assertThat(chats.detail(id, "b").unreadMessageCount()).isEqualTo(1);
        chats.leave(id, "a");
        assertThat(chats.list("a", 0)).isEmpty();
        assertThat(chats.detail(id, "a").id()).isEqualTo(id);
        assertThat(chats.list("a", 0)).isEmpty(); // Detail does not unhide the room.
        String outsider = "outsider";
        user(outsider);
        assertThatThrownBy(() -> chats.detail(id, outsider))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThatThrownBy(() -> chats.detail(Long.MAX_VALUE, "a"))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        users.deleteById(b);
        assertThat(chats.detail(id, "a").otherUserName()).isEqualTo("탈퇴한 사용자");
    }

    @Test void unreadCountsAreIsolatedByPostRoom() {
        Long one = chats.create("a", b, FOUND, 1L).id();
        Long two = chats.create("a", b, FOUND, 2L).id();
        chats.send(one, "b", "one");
        chats.send(two, "b", "two");
        chats.send(two, "b", "three");
        assertThat(chats.list("a", 0)).extracting(ChatService.RoomView::unreadMessageCount)
                .containsExactly(2L, 1L);
        // Badge number: every room of the user together, own messages excluded.
        assertThat(messages.countUnreadForUser(a)).isEqualTo(3L);
        assertThat(messages.countUnreadForUser(b)).isZero();
        chats.send(one, "a", "reply");
        assertThat(messages.countUnreadForUser(a)).isEqualTo(3L);
        assertThat(messages.countUnreadForUser(b)).isEqualTo(1L);
    }
}
