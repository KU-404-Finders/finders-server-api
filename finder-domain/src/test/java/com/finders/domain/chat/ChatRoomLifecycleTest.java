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
import static org.assertj.core.api.Assertions.*;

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
            factory.setPackagesToScan("com.finders.domain.chat", "com.finders.domain.user.domain");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop"));
            return factory;
        }
        @Bean JpaTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }
    }
    @Autowired ChatService chats;
    @Autowired ChatRoomRepository rooms;
    @Autowired ChatMessageRepository messages;
    @Autowired UserRepository users;
    Long a;
    Long b;
    @BeforeEach void prepare() {
        messages.deleteAll(); rooms.deleteAll(); users.deleteAll();
        a = user("a"); b = user("b");
    }
    Long user(String email) {
        return users.save(User.builder().email(email).name(email).password("test-only")
                .role(UserRole.USER).build()).getId();
    }
    @Test void leaveReopenAndNewMessagePreserveHistoryAndReadState() {
        Long id = chats.create("a", b).id();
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
        assertThat(chats.create("a", b).id()).isEqualTo(id);
        chats.requireVisibleMember(id, "a");
        assertThat(chats.list("a", 0)).hasSize(1);
        assertThat(chats.list("b", 0)).isEmpty();
        chats.leave(id, "a");
        assertThat(chats.send(id, "b", "new").unreadCount()).isEqualTo(1);
        assertThat(chats.list("a", 0)).hasSize(1);
        assertThat(chats.list("b", 0)).hasSize(1);
        assertThat(chats.history(id, "a", null, 50))
                .extracting(ChatService.MessageView::unreadCount).containsExactly(1, 0);
        assertThat(chats.create("b", a).id()).isEqualTo(id);
        assertThat(rooms.count()).isEqualTo(1);
    }
    @Test void simultaneousReverseCreationReusesOneRoom() throws Exception {
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(6)) {
            var results = new ArrayList<Future<Long>>();
            for (int i = 0; i < 6; i++) {
                boolean reverse = i % 2 == 0;
                results.add(pool.submit(() -> { start.await();
                    return chats.create(reverse ? "b" : "a", reverse ? a : b).id(); }));
            }
            start.countDown();
            Set<Long> ids = new HashSet<>();
            for (var result : results) ids.add(result.get(20, TimeUnit.SECONDS));
            assertThat(ids).hasSize(1);
            assertThat(rooms.count()).isEqualTo(1);
        }
    }
    @Test void databaseAlsoRejectsReverseDuplicate() {
        chats.create("a", b);
        assertThatThrownBy(() -> rooms.saveAndFlush(new ChatRoom(b, a)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }
    @Test void legacyDuplicatesRemainIntactAndOldestIsReused() {
        var first = new ChatRoom(a, b);
        var second = new ChatRoom(b, a);
        for (var room : List.of(first, second)) {
            ReflectionTestUtils.setField(room, "participantLowId", null);
            ReflectionTestUtils.setField(room, "participantHighId", null);
            rooms.save(room);
        }
        chats.send(second.getId(), "a", "legacy history");
        assertThat(chats.create("b", a).id()).isEqualTo(first.getId());
        assertThat(rooms.count()).isEqualTo(2);
        assertThat(chats.history(second.getId(), "b", null, 50)).hasSize(1);
    }
    @Test void outsiderCannotLeaveAndInvalidMessageDoesNotUnhide() {
        user("outsider");
        Long id = chats.create("a", b).id();
        assertThatThrownBy(() -> chats.leave(id, "outsider"))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        chats.leave(id, "a");
        assertThatThrownBy(() -> chats.send(id, "b", " ")).isInstanceOf(IllegalArgumentException.class);
        assertThat(chats.list("a", 0)).isEmpty();
    }
}
