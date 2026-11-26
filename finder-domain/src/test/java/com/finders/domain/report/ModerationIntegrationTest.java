package com.finders.domain.report;

import com.finders.common.dto.report.CreateReportRequest;
import com.finders.common.enums.*;
import com.finders.domain.block.*;
import com.finders.domain.chat.*;
import com.finders.domain.user.domain.*;
import com.finders.domain.user.repository.UserRepository;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.domain.LostItem;
import com.finders.domain.lostitem.repository.LostItemRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.*;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;
import jakarta.persistence.EntityManagerFactory;
import javax.sql.DataSource;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Isolated H2 persistence/locking tests; no developer or production DB access. */
@SpringJUnitConfig(ModerationIntegrationTest.Config.class)
class ModerationIntegrationTest {
    @Configuration
    @EnableTransactionManagement
    @EnableJpaAuditing
    @EnableJpaRepositories(basePackageClasses = {UserRepository.class, UserBlockRepository.class,
            PostReportRepository.class, ChatRoomRepository.class})
    @Import({ReportService.class, UserBlockService.class, ChatService.class})
    static class Config {
        @Bean DataSource dataSource() {
            return new DriverManagerDataSource("jdbc:h2:mem:moderation-" + UUID.randomUUID()
                    + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
        }
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(source);
            factory.setPackagesToScan("com.finders.domain.report", "com.finders.domain.block",
                    "com.finders.domain.chat", "com.finders.domain.user.domain");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop"));
            return factory;
        }
        @Bean JpaTransactionManager transactionManager(EntityManagerFactory emf) { return new JpaTransactionManager(emf); }
        @Bean FoundItemRepository foundItemRepository() { return mock(FoundItemRepository.class); }
        @Bean LostItemRepository lostItemRepository() { return mock(LostItemRepository.class); }
        @Bean ChatPostLookup chatPostLookup() { return mock(ChatPostLookup.class); }
    }
    @Autowired ReportService reports;
    @Autowired PostReportRepository reportRows;
    @Autowired UserBlockService blocks;
    @Autowired UserBlockRepository blockRows;
    @Autowired UserRepository users;
    @Autowired FoundItemRepository found;
    @Autowired LostItemRepository lost;
    @Autowired ChatService chats;
    @Autowired ChatRoomRepository rooms;
    @Autowired ChatMessageRepository messages;
    User a, b, c;

    @BeforeEach void prepare() {
        messages.deleteAll(); rooms.deleteAll(); reportRows.deleteAll(); blockRows.deleteAll(); users.deleteAll();
        reset(found, lost);
        a = user("a"); b = user("b"); c = user("c");
        when(found.findById(1L)).thenReturn(Optional.of(FoundItem.builder().user(b).title("습득물 제목").build()));
        when(lost.findById(1L)).thenReturn(Optional.of(LostItem.builder().user(b).title("분실물 제목").build()));
    }
    User user(String email) {
        return users.save(User.builder().email(email).name(email).password("test-only").role(UserRole.USER).build());
    }
    CreateReportRequest request(PostType type, ReportReason reason) {
        return new CreateReportRequest(type, 1L, reason, null);
    }

    @Test void reportPersistsReasonOwnerAndTitleAndRetriesDoNotInflateCounts() {
        var first = reports.create("a", request(PostType.FOUND, ReportReason.SPAM_ADVERTISEMENT));
        var duplicate = reports.create("a", request(PostType.FOUND, ReportReason.OTHER));
        assertThat(duplicate.id()).isEqualTo(first.id());
        assertThat(duplicate.reason()).isEqualTo(ReportReason.SPAM_ADVERTISEMENT);
        assertThat(first.reportedUserId()).isEqualTo(b.getId());
        assertThat(first.postTitle()).isEqualTo("습득물 제목");
        assertThat(first.reasonLabel()).isEqualTo("스팸 또는 광고성 게시글");
        assertThat(first.status()).isEqualTo("RECEIVED");
        reports.create("c", request(PostType.FOUND, ReportReason.FALSE_INFORMATION));
        assertThat(reports.mine("a", 0)).extracting(r -> r.id()).containsExactly(first.id());
        assertThat(reports.mine("b", 0)).isEmpty();
        assertThat(reportRows.count()).isEqualTo(2);
    }

    @Test void sameNumericPostIdInDifferentTablesIsReportedSeparately() {
        var f = reports.create("a", request(PostType.FOUND, ReportReason.OTHER));
        var l = reports.create("a", request(PostType.LOST, ReportReason.UNRELATED_CONTENT));
        assertThat(f.id()).isNotEqualTo(l.id());
        assertThat(l.postTitle()).isEqualTo("분실물 제목");
        assertThatThrownBy(() -> reports.create("b", request(PostType.FOUND, ReportReason.OTHER)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> reports.create("a", new CreateReportRequest(PostType.FOUND, 999L, ReportReason.OTHER, null)))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> reports.create("unknown", request(PostType.FOUND, ReportReason.OTHER)))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(reportRows.count()).isEqualTo(2);
    }

    @Test void concurrentRepeatedReportCreatesOnlyOneRow() throws Exception {
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(4)) {
            var tasks = new ArrayList<Future<Long>>();
            for (int i = 0; i < 4; i++) tasks.add(pool.submit(() -> {
                start.await(); return reports.create("a", request(PostType.FOUND, ReportReason.OTHER)).id();
            }));
            start.countDown();
            var ids = new HashSet<Long>();
            for (var task : tasks) ids.add(task.get(20, TimeUnit.SECONDS));
            assertThat(ids).hasSize(1);
            assertThat(reportRows.count()).isEqualTo(1);
        }
    }

    @Test void blockPreventsChatBothWaysIncludingExistingRoomAndUnblockRestoresHistory() {
        Long room = chats.create("a", b.getId(), null, null).id();
        var sent = chats.send(room, "a", "보존할 메시지");
        chats.markRead(room, "b", sent.id());
        var first = blocks.block("a", b.getId());
        assertThat(blocks.block("a", b.getId())).isEqualTo(first);
        assertThat(blockRows.count()).isEqualTo(1);
        assertThat(blocks.mine("a", 0)).hasSize(1);
        assertThat(blocks.mine("b", 0)).isEmpty();
        assertThat(chats.list("a", 0)).isEmpty();
        assertThat(chats.list("b", 0)).isEmpty();
        assertThatThrownBy(() -> chats.create("a", b.getId(), null, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> chats.create("b", a.getId(), null, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> chats.send(room, "a", "차단 후 전송")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> chats.send(room, "b", "차단 후 전송")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> chats.requireMember(room, "b")).isInstanceOf(AccessDeniedException.class);
        assertThat(chats.history(room, "a", null, 50)).hasSize(1);
        blocks.unblock("a", b.getId());
        blocks.unblock("a", b.getId());
        assertThat(chats.create("a", b.getId(), null, null).id()).isEqualTo(room);
        assertThat(chats.list("a", 0)).hasSize(1);
        assertThat(chats.history(room, "a", null, 50).getFirst().unreadCount()).isZero();
        assertThat(chats.send(room, "b", "해제 후 전송").content()).isEqualTo("해제 후 전송");
    }

    @Test void unblockOnlyRemovesActorsOwnBlockAndRejectsSelfOrUnknownTargets() {
        assertThatThrownBy(() -> blocks.block("a", a.getId())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> blocks.block("a", 999999L)).isInstanceOf(IllegalArgumentException.class);
        blocks.block("a", b.getId()); blocks.block("b", a.getId());
        blocks.unblock("a", b.getId());
        assertThatThrownBy(() -> blocks.requireCommunicationAllowed(a.getId(), b.getId()))
                .isInstanceOf(AccessDeniedException.class);
        blocks.unblock("b", a.getId());
        blocks.requireCommunicationAllowed(a.getId(), b.getId());
        assertThat(blockRows.count()).isZero();
    }

    @Test void blockNamesComeFromCurrentUsersAndPreserveListOrder() {
        var first = blocks.block("a", b.getId());
        blocks.block("a", c.getId());
        assertThat(first.blockedUserName()).isEqualTo("b");
        org.springframework.test.util.ReflectionTestUtils.setField(b, "name", "변경된 이름");
        users.saveAndFlush(b);

        var list = blocks.mine("a", 0);
        assertThat(list).extracting(row -> row.blockedUserId()).containsExactly(c.getId(), b.getId());
        assertThat(list).extracting(row -> row.blockedUserName()).containsExactly("c", "변경된 이름");
        assertThat(list.getLast().createdAt()).isEqualTo(first.createdAt());
        assertThat(blocks.block("a", b.getId()).blockedUserName()).isEqualTo("변경된 이름");
        assertThat(blocks.mine("b", 0)).isEmpty();
        assertThat(blocks.mine("a", 1)).isEmpty();

        // Support older orphaned block rows even when withdrawal cleanup was not run.
        users.deleteById(c.getId());
        assertThat(blocks.mine("a", 0).getFirst().blockedUserName()).isEqualTo("탈퇴한 사용자");
    }
}
