package com.finders.domain.admin;

import com.finders.common.enums.*;
import com.finders.domain.user.domain.*;
import com.finders.domain.user.repository.UserRepository;
import com.finders.domain.report.*;
import com.finders.domain.founditem.domain.FoundItem;
import com.finders.domain.founditem.repository.FoundItemRepository;
import com.finders.domain.lostitem.repository.LostItemRepository;
import com.finders.domain.founditem.service.FoundItemService;
import com.finders.domain.lostitem.service.LostItemService;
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
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringJUnitConfig(AdminPersistenceTest.Config.class)
class AdminPersistenceTest {
    @Configuration @EnableTransactionManagement @EnableJpaAuditing
    @EnableJpaRepositories(basePackageClasses = {UserRepository.class, PostReportRepository.class, AdminAuditRepository.class})
    @Import(AdminService.class)
    static class Config {
        @Bean DataSource dataSource() {
            return new DriverManagerDataSource("jdbc:h2:mem:admin-" + UUID.randomUUID()
                    + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
        }
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source) {
            var f = new LocalContainerEntityManagerFactoryBean(); f.setDataSource(source);
            f.setPackagesToScan("com.finders.domain.admin", "com.finders.domain.report", "com.finders.domain.user.domain");
            f.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            f.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop")); return f;
        }
        @Bean JpaTransactionManager transactionManager(EntityManagerFactory emf) { return new JpaTransactionManager(emf); }
        @Bean FoundItemRepository foundItemRepository() { return mock(FoundItemRepository.class); }
        @Bean LostItemRepository lostItemRepository() { return mock(LostItemRepository.class); }
        @Bean FoundItemService foundItemService() { return mock(FoundItemService.class); }
        @Bean LostItemService lostItemService() { return mock(LostItemService.class); }
    }
    @Autowired AdminService admin;
    @Autowired UserRepository users;
    @Autowired PostReportRepository reports;
    @Autowired AdminAuditRepository audits;
    @Autowired FoundItemRepository found;
    @Autowired LostItemRepository lost;
    @Autowired FoundItemService foundService;
    @Autowired LostItemService lostService;
    User operator, reporter, owner;
    @BeforeEach void setup() {
        audits.deleteAll(); reports.deleteAll(); users.deleteAll(); reset(found, lost, foundService, lostService);
        operator = user("admin", UserRole.ADMIN); reporter = user("reporter", UserRole.USER); owner = user("owner", UserRole.USER);
    }
    User user(String email, UserRole role) { return users.save(User.builder().email(email).name(email).password("hash").role(role).build()); }
    PostReport report() { return reports.save(new PostReport(reporter.getId(), owner.getId(), PostType.FOUND,
            1L, "신고 당시 제목", ReportReason.FALSE_INFORMATION, "상세 설명")); }

    @Test void normalUsersCannotCallAdminServiceEvenOutsideHttpSecurity() {
        assertThatThrownBy(() -> admin.dashboard("reporter")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> admin.setSuspension("reporter", owner.getId(), true, "test"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(audits.count()).isZero();
    }
    @Test void pendingCountPaginationNamesAndDismissalArePersistedAndIdempotent() {
        var first = report();
        reports.save(new PostReport(owner.getId(), reporter.getId(), PostType.LOST, 1L, "다른 글", ReportReason.OTHER, null));
        assertThat(admin.dashboard("admin").pendingReportCount()).isEqualTo(2);
        var page = admin.reports("admin", ReportStatus.RECEIVED, 0, 1);
        assertThat(page.items()).hasSize(1); assertThat(page.hasNext()).isTrue();
        var processed = admin.processReport("admin", first.getId(), AdminReportAction.DISMISS_REPORT, "검토 완료");
        assertThat(processed.isProcessed()).isTrue();
        assertThat(processed.processedAction()).isEqualTo("신고 반려");
        assertThat(processed.reporterName()).isEqualTo("reporter");
        assertThat(processed.reportedUserName()).isEqualTo("owner");
        assertThat(processed.processedBy()).isEqualTo(operator.getId());
        assertThat(admin.dashboard("admin").pendingReportCount()).isEqualTo(1);
        assertThat(admin.reports("admin", ReportStatus.DISMISSED, 0, 20).items()).hasSize(1);
        admin.processReport("admin", first.getId(), AdminReportAction.DISMISS_REPORT, "재시도");
        assertThat(audits.count()).isEqualTo(1);
        assertThatThrownBy(() -> admin.processReport("admin", first.getId(), AdminReportAction.DELETE_POST, null))
                .isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(foundService, lostService);
    }
    @Test void suspensionAndRestoreArePersistedWithoutAllowingAdminSelfSuspension() {
        var report = report();
        admin.processReport("admin", report.getId(), AdminReportAction.SUSPEND_USER, "반복 위반");
        assertThat(users.findById(owner.getId()).orElseThrow().isSuspended()).isTrue();
        assertThat(admin.user("admin", owner.getId()).suspensionReason()).isEqualTo("반복 위반");
        admin.setSuspension("admin", owner.getId(), false, "해제 사유");
        assertThat(users.findById(owner.getId()).orElseThrow().isSuspended()).isFalse();
        assertThat(admin.audits("admin", 0, 20).items()).hasSize(3);
        assertThatThrownBy(() -> admin.setSuspension("admin", operator.getId(), true, null))
                .isInstanceOf(AccessDeniedException.class);
        var otherAdmin = user("another-admin", UserRole.ADMIN);
        assertThatThrownBy(() -> admin.setSuspension("admin", otherAdmin.getId(), true, null))
                .isInstanceOf(AccessDeniedException.class);
    }
    @Test void reportDeletionDelegatesExistingCleanupAndPreservesReportSnapshot() {
        var r = report();
        when(found.findById(1L)).thenReturn(Optional.of(FoundItem.builder().user(owner).title("현재 제목").build()));
        var result = admin.processReport("admin", r.getId(), AdminReportAction.DELETE_POST, "위반 글");
        verify(foundService).delete("owner", 1L); verifyNoInteractions(lostService);
        assertThat(result.postTitle()).isEqualTo("신고 당시 제목");
        assertThat(result.status()).isEqualTo("ACTION_TAKEN");
        assertThat(audits.count()).isEqualTo(1);
    }
    @Test void alreadyDeletedPostReportCanStillBeProcessedAndInvalidPaginationIsRejected() {
        var r = report();
        assertThat(admin.processReport("admin", r.getId(), AdminReportAction.DELETE_POST, "이미 삭제됨").isProcessed()).isTrue();
        verifyNoInteractions(foundService, lostService);
        assertThatThrownBy(() -> admin.users("admin", null, -1, 20)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> admin.posts("admin", PostType.FOUND, 0, 101)).isInstanceOf(IllegalArgumentException.class);
    }
}
