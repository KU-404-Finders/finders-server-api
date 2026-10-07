package com.finders.app.embedding;

import com.finders.domain.embedding.service.ItemEmbeddingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "finders.features.enabled", havingValue = "true")
public class EmbeddingScheduler {
    private static final Logger log = LoggerFactory.getLogger(EmbeddingScheduler.class);
    private final ItemEmbeddingService service;

    public EmbeddingScheduler(ItemEmbeddingService service, FeatureSchemaBootstrap.FeatureSchemaReady schemaReady) { this.service = service; }

    @Bean
    public TaskScheduler embeddingTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("embedding-job-");
        return scheduler;
    }

    @Scheduled(scheduler = "embeddingTaskScheduler",
            fixedDelayString = "${finders.features.poll-delay-ms:5000}",
            initialDelayString = "${finders.features.initial-delay-ms:10000}")
    public void processCommittedJobs() {
        try {
            service.processBatch();
        } catch (RuntimeException failure) {
            log.warn("Embedding batch failed; durable jobs remain recoverable failureType={}",
                    failure.getClass().getSimpleName());
        }
    }
}
