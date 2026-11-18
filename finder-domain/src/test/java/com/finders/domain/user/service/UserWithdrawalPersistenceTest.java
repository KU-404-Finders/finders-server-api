package com.finders.domain.user.service;

import com.finders.domain.user.domain.*;
import com.finders.domain.user.repository.*;
import com.finders.domain.lostitem.domain.*;
import com.finders.domain.lostitem.repository.*;
import com.finders.domain.founditem.domain.*;
import com.finders.domain.founditem.repository.*;
import com.finders.domain.push.repository.PushDeviceRepository;
import com.finders.domain.block.*;
import com.finders.domain.chat.*;
import com.finders.common.enums.*;
import jakarta.persistence.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.*;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import javax.sql.DataSource;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@SpringJUnitConfig(UserWithdrawalPersistenceTest.Config.class)
class UserWithdrawalPersistenceTest {
    @Configuration @EnableJpaAuditing @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = {UserRepository.class, LostItemRepository.class,
            FoundItemRepository.class, PushDeviceRepository.class, UserBlockRepository.class, ChatRoomRepository.class})
    @Import(UserWithdrawalService.class)
    static class Config {
        @Bean DataSource dataSource() { return new DriverManagerDataSource(
                "jdbc:h2:mem:withdrawal-" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", ""); }
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source) {
            var factory = new LocalContainerEntityManagerFactoryBean(); factory.setDataSource(source);
            factory.setPackagesToScan("com.finders.domain.user.domain", "com.finders.domain.lostitem.domain",
                    "com.finders.domain.founditem.domain", "com.finders.domain.push.domain",
                    "com.finders.domain.block", "com.finders.domain.chat");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop")); return factory;
        }
        @Bean JpaTransactionManager transactionManager(EntityManagerFactory emf) { return new JpaTransactionManager(emf); }
    }
    @Autowired UserWithdrawalService service;
    @Autowired UserRepository users;
    @Autowired LostItemRepository lost;
    @Autowired FoundItemRepository found;
    @Autowired LostItemCommentRepository comments;
    @Autowired WithdrawalCleanupRepository jobs;
    @Autowired ChatRoomRepository rooms;
    @Autowired JpaTransactionManager manager;
    @PersistenceContext EntityManager em;

    @Test void deletesReturnedAndSearchingPostsCommentsAndLocationsAndAllowsFreshAccount() {
        Long[] ids = new TransactionTemplate(manager).execute(status -> {
            var user = User.builder().email("member@konkuk.ac.kr").name("탈퇴회원").password("hash").role(UserRole.USER).build();
            user.setSuspension(true, "test"); em.persist(user);
            var other = User.builder().email("other@konkuk.ac.kr").name("다른회원").password("hash").role(UserRole.USER).build();
            em.persist(other);
            var item = LostItem.builder().user(user).title("분실").kind("기타").content("설명")
                    .imageUrl("/uploads/lost.jpg").itemStatus(ItemStatus.RETURNED).build();
            item.addIndoorSpot(new LostItemIndoorSpot("공학관", 1, 0)); em.persist(item);
            var remaining = LostItem.builder().user(other).title("남는글").kind("기타").content("설명")
                    .itemStatus(ItemStatus.SEARCHING).build(); em.persist(remaining);
            em.persist(new LostItemComment(item, other, "다른 사람의 댓글"));
            em.persist(new LostItemComment(remaining, user, "내 댓글"));
            em.persist(new LostItemComment(remaining, other, "남는 댓글"));
            var foundItem = FoundItem.builder().user(user).title("습득").kind("기타").content("설명")
                    .imageUrl("/uploads/found.jpg").itemStatus(ItemStatus.SEARCHING)
                    .locationType(FoundLocationType.INDOOR).buildingName("공학관").floor(1).build();
            foundItem.addAssociatedBuilding(1, "공학관"); em.persist(foundItem);
            em.persist(new FoundItemComment(foundItem, other, "댓글"));
            var room = new ChatRoom(user.getId(), other.getId()); em.persist(room);
            return new Long[]{user.getId(), other.getId(), item.getId(), remaining.getId(), room.getId(), foundItem.getId()};
        });
        service.withdraw(ids[0]);
        assertThat(users.findById(ids[0])).isEmpty();
        assertThat(lost.findById(ids[2])).isEmpty(); assertThat(found.findById(ids[5])).isEmpty();
        assertThat(lost.findById(ids[3])).isPresent();
        assertThat(comments.findByLostItemIdOrderByCreatedAtAsc(ids[3])).extracting(LostItemComment::getContent)
                .containsExactly("남는 댓글");
        assertThat(rooms.findById(ids[4])).isPresent();
        assertThat(jobs.findAll()).extracting(WithdrawalCleanup::getKind).containsExactlyInAnyOrder("LOST", "FOUND", "ACCOUNT");
        var fresh = users.saveAndFlush(User.builder().email("member@konkuk.ac.kr").name("재가입")
                .password("new-hash").role(UserRole.USER).build());
        assertThat(fresh.getId()).isNotEqualTo(ids[0]); assertThat(fresh.isSuspended()).isFalse();
        service.withdraw(ids[0]); // 이전 계정 ID로 재시도해도 새 계정은 삭제하지 않는다.
        assertThat(users.findById(fresh.getId())).isPresent();
    }

    @Test void rollbackRestoresAccountAndDoesNotLeaveCleanupWork() {
        var user = users.saveAndFlush(User.builder().email("rollback@konkuk.ac.kr").name("회원")
                .password("hash").role(UserRole.USER).build());
        long before = jobs.count();
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            service.withdraw(user.getId()); status.setRollbackOnly();
        });
        assertThat(users.findById(user.getId())).isPresent(); assertThat(jobs.count()).isEqualTo(before);
    }
}
