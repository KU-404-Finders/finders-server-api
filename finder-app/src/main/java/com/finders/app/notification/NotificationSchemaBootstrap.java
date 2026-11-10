package com.finders.app.notification;

import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "notifications.enabled", havingValue = "true")
public class NotificationSchemaBootstrap {
    @Bean
    public NotificationSchemaReady notificationSchemaReady(DataSource dataSource, EntityManagerFactory emf) {
        // Separate opt-in history; never claim ownership of legacy application/AI migrations.
        Flyway.configure().dataSource(dataSource).locations("classpath:db/notification-migration")
                .table("flyway_notification_schema_history").baselineVersion("0").baselineOnMigrate(true)
                .baselineDescription("Existing application; notification queue")
                .cleanDisabled(true).validateOnMigrate(true).load().migrate();
        return new NotificationSchemaReady();
    }

    public record NotificationSchemaReady() {}
}
