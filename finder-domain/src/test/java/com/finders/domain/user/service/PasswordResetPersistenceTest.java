package com.finders.domain.user.service;

import com.finders.common.dto.PasswordResetConfirmRequest;
import com.finders.common.exception.PasswordResetUnavailableException;
import com.finders.domain.user.domain.User;
import com.finders.domain.user.domain.UserRole;
import com.finders.domain.user.repository.UserRepository;
import com.finders.external.email.service.EmailService;
import com.finders.external.redis.service.*;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.event.TransactionalEventListener;

import javax.sql.DataSource;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringJUnitConfig(PasswordResetPersistenceTest.Config.class)
class PasswordResetPersistenceTest {
    @Configuration
    @EnableJpaAuditing
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = UserRepository.class)
    @Import({PasswordResetService.class, CompletionRecorder.class})
    static class Config {
        @Bean DataSource dataSource() {
            return new DriverManagerDataSource("jdbc:h2:mem:password-reset-" + UUID.randomUUID()
                    + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "");
        }
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setPackagesToScan("com.finders.domain.user.domain");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop"));
            return factory;
        }
        @Bean JpaTransactionManager transactionManager(EntityManagerFactory factory) { return new JpaTransactionManager(factory); }
        @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(4); }
        @Bean PasswordResetStore store() { return mock(PasswordResetStore.class); }
        @Bean RedisService redis() { return mock(RedisService.class); }
        @Bean EmailService email() { return mock(EmailService.class); }
    }

    static class CompletionRecorder {
        final AtomicInteger completed = new AtomicInteger();
        @TransactionalEventListener
        public void completed(PasswordResetCompleted event) { completed.incrementAndGet(); }
    }

    @Autowired PasswordResetService resets;
    @Autowired PasswordResetStore store;
    @Autowired RedisService redis;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired CompletionRecorder notifications;
    private final String email = "student@konkuk.ac.kr";
    private final String token = PasswordResetSecrets.fingerprint(email) + "." + PasswordResetSecrets.randomToken();

    @BeforeEach
    void prepare() {
        reset(store, redis);
        notifications.completed.set(0);
        users.deleteAll();
        users.saveAndFlush(User.builder().email(email).password(passwords.encode("old123"))
                .name("홍길동").role(UserRole.USER).build());
        when(store.consumeToken(anyString(), anyString())).thenReturn(users.findByEmail(email).orElseThrow().getId() + ":" + email);
    }

    @Test
    void commitsNewHashAndPublishesCompletionAfterCommit() {
        resets.confirmReset(new PasswordResetConfirmRequest(token, "new123", "new123"), "ip");
        String persisted = users.findByEmail(email).orElseThrow().getPassword();
        assertThat(passwords.matches("new123", persisted)).isTrue();
        assertThat(passwords.matches("old123", persisted)).isFalse();
        assertThat(notifications.completed).hasValue(1);
        verify(redis).deleteValues("RT:USER:" + users.findByEmail(email).orElseThrow().getId());
    }

    @Test
    void rollsBackDatabaseAndDoesNotNotifyWhenRefreshRevocationFails() {
        doThrow(new IllegalStateException("offline")).when(redis).deleteValues(anyString());
        assertThatThrownBy(() -> resets.confirmReset(new PasswordResetConfirmRequest(token, "new123", "new123"), "ip"))
                .isInstanceOf(PasswordResetUnavailableException.class);
        assertThat(passwords.matches("old123", users.findByEmail(email).orElseThrow().getPassword())).isTrue();
        assertThat(notifications.completed).hasValue(0);
    }
}
