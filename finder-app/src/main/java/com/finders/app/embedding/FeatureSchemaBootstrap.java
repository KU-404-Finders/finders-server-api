package com.finders.app.embedding;

import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import javax.sql.DataSource;

/** Explicit opt-in. The EntityManagerFactory dependency lets Hibernate bootstrap ordinary tables first. */
@Configuration
@ConditionalOnProperty(name="finders.features.enabled",havingValue="true")
public class FeatureSchemaBootstrap {
    @Bean
    public FeatureSchemaReady featureSchemaReady(DataSource dataSource, EntityManagerFactory entityManagerFactory) {
        Flyway.configure().dataSource(dataSource).locations("classpath:db/features-migration")
                .table("flyway_feature_schema_history").baselineVersion("0").baselineOnMigrate(true)
                .baselineDescription("Existing application schema; opt-in feature store")
                .cleanDisabled(true).validateOnMigrate(true).load().migrate();
        return new FeatureSchemaReady();
    }
    public record FeatureSchemaReady() { }
}
