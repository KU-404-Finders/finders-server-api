package com.finders.domain.push;

import com.finders.domain.push.domain.*;
import com.finders.domain.push.repository.PushDeviceRepository;
import com.finders.domain.push.service.PushTargets;
import com.finders.domain.user.domain.*;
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

@SpringJUnitConfig(PushTargetsPersistenceTest.Config.class)
class PushTargetsPersistenceTest {
    @Configuration
    @EnableTransactionManagement
    @EnableJpaAuditing
    @EnableJpaRepositories(basePackageClasses = PushDeviceRepository.class)
    @Import(PushTargets.class)
    static class Config {
        @Bean DataSource dataSource() {
            String postgres = System.getenv("PUSH_TEST_JDBC_URL");
            if (postgres != null && !postgres.isBlank()) {
                return new DriverManagerDataSource(postgres, "postgres", "");
            }
            return new DriverManagerDataSource("jdbc:h2:mem:push-" + UUID.randomUUID()
                    + ";DB_CLOSE_DELAY=-1", "sa", "");
        }
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource ds) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(ds);
            factory.setPackagesToScan("com.finders.domain.push.domain", "com.finders.domain.user.domain");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop",
                    "hibernate.physical_naming_strategy",
                    "org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl"));
            return factory;
        }
        @Bean JpaTransactionManager transactionManager(EntityManagerFactory emf) {
            return new JpaTransactionManager(emf);
        }
    }

    @Autowired PushTargets targets;
    @Autowired PushDeviceRepository devices;
    @Autowired JpaTransactionManager manager;
    @PersistenceContext EntityManager em;
    @Autowired DataSource dataSource;

    private Long newUser(String email) {
        return new TransactionTemplate(manager).execute(status -> {
            var user = User.builder().email(email).name("test")
                    .password("test-only").role(UserRole.USER).build();
            em.persist(user);
            return user.getId();
        });
    }

    @Test void returnsBothIosAndAndroidWithTheirPlatforms() {
        Long userId = newUser("mixed@konkuk.ac.kr");
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            User user = em.find(User.class, userId);
            em.persist(new PushDevice(user, PushPlatform.ANDROID, "android-fid"));
            em.persist(new PushDevice(user, PushPlatform.IOS, "ios-fid"));
        });
        assertThat(targets.forUser(userId)).extracting(PushTargets.Target::platform)
                .containsExactlyInAnyOrder(PushPlatform.ANDROID, PushPlatform.IOS);
        assertThat(targets.forUser(userId)).extracting(PushTargets.Target::installationId)
                .containsExactlyInAnyOrder("android-fid", "ios-fid");
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "PUSH_TEST_JDBC_URL", matches = ".+")
    void postgresMigrationExpandsLegacyCheckAndCanBeRepeated() throws Exception {
        Long userId = newUser("migration@konkuk.ac.kr");
        var tx = new TransactionTemplate(manager);
        try (var connection = dataSource.getConnection(); var sql = connection.createStatement()) {
            sql.execute("ALTER TABLE public.push_devices ADD CONSTRAINT legacy_android_only "
                    + "CHECK (platform IN ('ANDROID')) NOT VALID");
            assertThatThrownBy(() -> tx.executeWithoutResult(status ->
                    devices.upsert(userId, "IOS", "migrated-ios-fid")))
                    .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
            String migration = java.nio.file.Files.readString(java.nio.file.Path.of(
                    "../deploy/sql/20261104-ios-push-platform.sql"));
            sql.execute(migration);
            sql.execute(migration);
        }
        tx.executeWithoutResult(status -> devices.upsert(userId, "IOS", "migrated-ios-fid"));
        tx.executeWithoutResult(status -> devices.upsert(userId, "ANDROID", "migrated-android-fid"));
        assertThat(targets.forUser(userId)).extracting(PushTargets.Target::platform)
                .containsExactlyInAnyOrder(PushPlatform.IOS, PushPlatform.ANDROID);
        assertThatThrownBy(() -> tx.executeWithoutResult(status ->
                devices.upsert(userId, "UNKNOWN", "invalid-platform-fid")))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "PUSH_TEST_JDBC_URL", matches = ".+")
    void postgresUpsertReassignsOwnershipAndOldDeleteCannotRemoveNewRegistration() {
        Long a = newUser("a@konkuk.ac.kr");
        Long b = newUser("b@konkuk.ac.kr");
        var tx = new TransactionTemplate(manager);
        tx.executeWithoutResult(status -> devices.upsert(a, "ANDROID", "upsert-fid"));
        var old = targets.forUser(a).getFirst();
        tx.executeWithoutResult(status -> devices.upsert(a, "ANDROID", "upsert-fid"));
        assertThat(targets.forUser(a)).hasSize(1);
        targets.removeUnregistered(old);
        assertThat(devices.existsById(old.id())).isTrue();
        tx.executeWithoutResult(status -> devices.upsert(b, "ANDROID", "upsert-fid"));
        tx.executeWithoutResult(status -> devices.deleteOwnedDevice("upsert-fid", a));
        assertThat(targets.forUser(a)).isEmpty();
        assertThat(targets.forUser(b)).hasSize(1);
        tx.executeWithoutResult(status -> devices.deleteOwnedDevice("upsert-fid", b));
        tx.executeWithoutResult(status -> devices.deleteOwnedDevice("upsert-fid", b));
        assertThat(targets.forUser(b)).isEmpty();
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named = "PUSH_TEST_JDBC_URL", matches = ".+")
    void postgresConcurrentRegistrationKeepsSingleDevice() throws Exception {
        Long id = newUser("concurrent@konkuk.ac.kr");
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var start = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.Callable<Void> register = () -> {
                start.await();
                new TransactionTemplate(manager).executeWithoutResult(status ->
                        devices.upsert(id, "ANDROID", "concurrent-fid"));
                return null;
            };
            var first = pool.submit(register);
            var second = pool.submit(register);
            start.countDown();
            first.get(10, java.util.concurrent.TimeUnit.SECONDS);
            second.get(10, java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(targets.forUser(id)).hasSize(1);
    }

    @Test void oldFailureCannotRemoveReRegisteredDeviceAndCurrentFailureCan() {
        var tx = new TransactionTemplate(manager);
        Long userId = tx.execute(status -> {
            var user = User.builder().email("push-test@konkuk.ac.kr").name("test")
                    .password("not-a-real-password").role(UserRole.USER).build();
            em.persist(user);
            em.persist(new PushDevice(user, PushPlatform.ANDROID, "test-fid"));
            return user.getId();
        });
        var old = targets.forUser(userId).getFirst();
        assertThat(targets.isCurrent(old)).isTrue();
        // Simulate the timestamp changed by an upsert without relying on clock resolution.
        tx.executeWithoutResult(status -> em.createQuery(
                "update PushDevice d set d.updatedAt = :time where d.id = :id")
                .setParameter("time", old.updatedAt().plusSeconds(1))
                .setParameter("id", old.id()).executeUpdate());
        assertThat(targets.isCurrent(old)).isFalse();
        targets.removeUnregistered(old);
        assertThat(devices.existsById(old.id())).isTrue();
        var current = targets.forUser(userId).getFirst();
        targets.removeUnregistered(current);
        assertThat(devices.existsById(old.id())).isFalse();
    }

    @Test void wrongOwnerCannotUseCleanupSnapshot() {
        var tx = new TransactionTemplate(manager);
        Long userId = tx.execute(status -> {
            var user = User.builder().email("owner@konkuk.ac.kr").name("test")
                    .password("not-a-real-password").role(UserRole.USER).build();
            em.persist(user);
            em.persist(new PushDevice(user, PushPlatform.ANDROID, "owner-fid"));
            return user.getId();
        });
        var current = targets.forUser(userId).getFirst();
        var wrongOwner = new PushTargets.Target(current.id(), userId + 100,
                current.installationId(), current.updatedAt(), current.platform());
        assertThat(targets.isCurrent(wrongOwner)).isFalse();
        targets.removeUnregistered(wrongOwner);
        assertThat(devices.existsById(current.id())).isTrue();
    }
}
