package com.finders.domain.embedding.service;

import com.finders.domain.embedding.config.EmbeddingIndexProperties;
import com.finders.domain.embedding.domain.*;
import com.finders.domain.embedding.domain.ItemEmbedding.Job;
import com.finders.domain.embedding.domain.ItemEmbedding.Modality;
import com.finders.domain.embedding.repository.ItemEmbeddingRepository;
import com.finders.external.ai.AiInferenceClient;
import com.finders.external.ai.AiProperties;
import com.finders.external.storage.ObjectStorageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/** Claims committed jobs, releases DB connections, then performs potentially slow HTTP requests. */
@Slf4j @Service
@ConditionalOnProperty(name = "finders.features.enabled", havingValue = "true")
public class ItemEmbeddingService {
    private final ItemEmbeddingRepository repository;
    private final AiInferenceClient ai;
    private final ObjectStorageService storage;
    private final EmbeddingIndexProperties indexing;
    private final AiProperties models;
    private final ApplicationEventPublisher events;
    private final AtomicBoolean running = new AtomicBoolean();
    public ItemEmbeddingService(ItemEmbeddingRepository repository, AiInferenceClient ai,
            ObjectStorageService storage, EmbeddingIndexProperties indexing, AiProperties models, ApplicationEventPublisher events) {
        this.repository=repository; this.ai=ai; this.storage=storage; this.indexing=indexing; this.models=models; this.events=events;
    }
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int processBatch() {
        if (!running.compareAndSet(false, true)) return 0;
        int processed=0;
        try {
            deliverRefreshes();
            if (!ai.isAvailable()) return 0;
            repository.expireExhausted(indexing.getMaxAttempts(), indexing.getBatchSize());
            for (; processed < indexing.getBatchSize(); processed++) {
                Optional<Job> next=repository.claim(indexing.getMaxAttempts(), indexing.getLeaseSeconds());
                if (next.isEmpty()) break;
                process(next.get());
            }
            deliverRefreshes();
            return processed;
        } finally { running.set(false); }
    }
    private void process(Job job) {
        try {
            if (job.textRequested()) processModality(job, Modality.TEXT);
            if (job.imageRequested()) processModality(job, Modality.IMAGE);
        } finally { repository.release(job); }
    }

    private void deliverRefreshes() {
        for (int i=0; i<indexing.getBatchSize(); i++) {
            var next=repository.claimRefresh(indexing.getMaxRefreshAttempts(),indexing.getRetryDelaySeconds());
            if (next.isEmpty()) return;
            var refresh=next.get();
            try {
                // Synchronous listeners must propagate delivery failures; ACK follows successful publication only.
                events.publishEvent(new ItemFeaturesChangedEvent(refresh.key(),refresh.generation(),refresh.token()));
                repository.acknowledgeRefresh(refresh);
            } catch (RuntimeException failure) {
                log.warn("Feature refresh delivery failed itemType={} itemId={} attempt={} failureType={}",
                        refresh.key().type(),refresh.key().id(),refresh.attempt(),failure.getClass().getSimpleName());
                try { repository.failRefresh(refresh); }
                catch (RuntimeException persistenceFailure) {
                    // Claim already persisted the next delivery time; restart will retry without an ACK.
                    log.warn("Feature refresh failure status could not be saved itemType={} itemId={}",
                            refresh.key().type(),refresh.key().id());
                }
            }
        }
    }
    private boolean processModality(Job job, Modality modality) {
        try {
            if (modality == Modality.TEXT) {
                var result=ai.extractAttributes(job.text()).orElseThrow(() -> new IllegalStateException("AI_DISABLED"));
                return repository.completeText(job,result,TextPipeline.expected(models));
            }
            var image=storage.readImage(job.imageUrl(),indexing.getMaxImageBytes());
            var result=ai.embedImage(image.bytes(),image.contentType()).orElseThrow(() -> new IllegalStateException("AI_DISABLED"));
            return repository.completeImage(job,result,ImagePipeline.expected(models));
        } catch (RuntimeException failure) {
            log.warn("Feature attempt failed itemType={} itemId={} modality={} failureType={}",
                    job.key().type(),job.key().id(),modality,failure.getClass().getSimpleName());
            try {
                repository.fail(job,modality,indexing.getMaxAttempts(),indexing.getRetryDelaySeconds(),
                        modality == Modality.TEXT ? "TEXT_ATTRIBUTES_FAILED" : "IMAGE_EMBEDDING_FAILED");
            } catch (RuntimeException persistenceFailure) {
                log.warn("Feature failure status could not be saved itemType={} itemId={} modality={}",
                        job.key().type(),job.key().id(),modality);
            }
            return false;
        }
    }
}
