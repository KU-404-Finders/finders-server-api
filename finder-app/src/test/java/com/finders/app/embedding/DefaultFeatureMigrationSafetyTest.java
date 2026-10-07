package com.finders.app.embedding;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;

import javax.sql.DataSource;
import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class DefaultFeatureMigrationSafetyTest {
    @Test
    void normalProductionConfigurationLeavesFeatureMigrationDisabled() {
        DataSource dataSource = mock(DataSource.class);
        new ApplicationContextRunner()
                .withInitializer(context -> {
                    context.getEnvironment().setActiveProfiles("prod");
                    var loader = new YamlPropertySourceLoader();
                    try {
                        for (String file : new String[]{"application.yaml", "application-prod.yaml"}) {
                            for (var source : loader.load(file, new ClassPathResource(file))) {
                                context.getEnvironment().getPropertySources().addFirst(source);
                            }
                        }
                    } catch (IOException failure) {
                        throw new IllegalStateException("Cannot read deployed configuration", failure);
                    }
                })
                .withBean(DataSource.class, () -> dataSource)
                .withUserConfiguration(FeatureSchemaBootstrap.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getEnvironment().getProperty("spring.flyway.enabled", Boolean.class)).isFalse();
                    assertThat(context).doesNotHaveBean(Flyway.class);
                    assertThat(context).doesNotHaveBean(FeatureSchemaBootstrap.FeatureSchemaReady.class);
                    verifyNoInteractions(dataSource);
                });
    }
}
