package com.finders.domain.chat;

import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import jakarta.persistence.EntityManagerFactory;
import javax.sql.DataSource;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real JPA transactions on an isolated in-memory DB; never touches the developer's PostgreSQL. */
@SpringJUnitConfig(ChatReadPersistenceTest.Config.class)
class ChatReadPersistenceTest {
    @Configuration
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = ChatRoomRepository.class)
    @Import(ChatService.class)
    static class Config {
        @Bean DataSource dataSource() {
            return new DriverManagerDataSource("jdbc:h2:mem:chat-read-" + UUID.randomUUID()
                    + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
        }
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setPackagesToScan("com.finders.domain.chat", "com.finders.domain.block");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop"));
            return factory;
        }
        @Bean JpaTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }
        @Bean UserRepository userRepository() { return mock(UserRepository.class); }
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
    private Long roomId;

    @BeforeEach void prepare() {
        messages.deleteAll();
        rooms.deleteAll();
        reset(users);
        User a = mock(User.class);
        User b = mock(User.class);
        when(a.getId()).thenReturn(10L);
        when(b.getId()).thenReturn(20L);
        when(users.findByEmail("a")).thenReturn(Optional.of(a));
        when(users.findByEmail("b")).thenReturn(Optional.of(b));
        when(users.existsById(20L)).thenReturn(true);
        when(users.findByIdForChatCreation(10L)).thenReturn(Optional.of(a));
        when(posts.require(com.finders.common.enums.ChatPostType.FOUND, 1L))
                .thenReturn(new ChatPostLookup.PostInfo(20L, "테스트 게시물"));
        roomId = chats.create("a", 20L, com.finders.common.enums.ChatPostType.FOUND, 1L).id();
    }

    @Test void persistsReadStateAcrossTransactionsAndKeepsNewMessagesUnread() {
        var first = chats.send(roomId, "a", "first");
        var second = chats.send(roomId, "a", "second");
        assertThat(first.unreadCount()).isEqualTo(1);
        chats.markRead(roomId, "b", first.id());
        assertThat(chats.readState(roomId, "a").recipientLastReadMessageId()).isEqualTo(first.id());
        assertThat(chats.history(roomId, "a", null, 50)).extracting(ChatService.MessageView::unreadCount)
                .containsExactly(1, 0);
        chats.markRead(roomId, "b", second.id());
        chats.markRead(roomId, "b", first.id());
        assertThat(chats.readState(roomId, "a").recipientLastReadMessageId()).isEqualTo(second.id());
        assertThat(chats.send(roomId, "a", "third").unreadCount()).isEqualTo(1);
        var reply = chats.send(roomId, "b", "reply");
        chats.markRead(roomId, "a", reply.id());
        assertThat(chats.history(roomId, "a", null, 50)).extracting(ChatService.MessageView::unreadCount)
                .containsExactly(0, 1, 0, 0);
    }

    @Test void rejectsMessagesFromAnotherRoomWithoutChangingCursor() {
        var other = rooms.save(new ChatRoom(10L, 30L));
        var foreign = chats.send(other.getId(), "a", "other room");
        assertThatThrownBy(() -> chats.markRead(roomId, "b", foreign.id()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(chats.readState(roomId, "a").recipientLastReadMessageId()).isNull();
    }

    @Test void concurrentReadersCannotLoseProgressOrOverwriteOtherParticipant() throws Exception {
        var first = chats.send(roomId, "a", "first");
        var second = chats.send(roomId, "a", "second");
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(3)) {
            var tasks = List.of(
                    executor.submit(() -> { start.await(); return chats.markRead(roomId, "b", second.id()); }),
                    executor.submit(() -> { start.await(); return chats.markRead(roomId, "b", first.id()); }),
                    executor.submit(() -> { start.await(); return chats.markRead(roomId, "a", first.id()); }));
            start.countDown();
            for (var task : tasks) task.get(15, TimeUnit.SECONDS);
        }
        var state = chats.readState(roomId, "a");
        assertThat(state.recipientLastReadMessageId()).isEqualTo(second.id());
        assertThat(state.creatorLastReadMessageId()).isEqualTo(first.id());
    }
}
