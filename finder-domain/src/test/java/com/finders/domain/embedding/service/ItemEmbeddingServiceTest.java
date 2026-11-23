package com.finders.domain.embedding.service;

import com.finders.domain.embedding.config.EmbeddingIndexProperties;
import com.finders.domain.embedding.domain.ItemEmbedding.ItemType;
import com.finders.domain.embedding.domain.ItemEmbedding.Job;
import com.finders.domain.embedding.domain.ItemEmbedding.Key;
import com.finders.domain.embedding.domain.ItemEmbedding.Modality;
import com.finders.domain.embedding.domain.ItemEmbedding.Refresh;
import com.finders.domain.embedding.repository.ItemEmbeddingRepository;
import com.finders.external.ai.AiInferenceClient;
import com.finders.external.ai.AiProperties;
import com.finders.external.ai.EmbeddingResult;
import com.finders.external.ai.TextAttributesResult;
import com.finders.domain.embedding.domain.TextPipeline;
import com.finders.domain.embedding.domain.ImagePipeline;
import com.finders.domain.embedding.domain.ItemFeaturesChangedEvent;
import org.springframework.context.ApplicationEventPublisher;
import java.util.List;
import com.finders.external.storage.ObjectStorageService;
import com.finders.external.storage.StoredImage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ItemEmbeddingServiceTest {
    private ItemEmbeddingRepository repository;
    private AiInferenceClient ai;
    private ObjectStorageService storage;
    private EmbeddingIndexProperties indexing;
    private AiProperties models;
    private ItemEmbeddingService service;
    private ApplicationEventPublisher events;

    @BeforeEach
    void setup() {
        repository = mock(ItemEmbeddingRepository.class);
        ai = mock(AiInferenceClient.class);
        storage = mock(ObjectStorageService.class);
        indexing = new EmbeddingIndexProperties();
        models = new AiProperties();
        events = mock(ApplicationEventPublisher.class);
        service = new ItemEmbeddingService(repository, ai, storage, indexing, models, events);
    }

    @Test
    void disabledAiDoesNotClaimOrConsumeRetries() {
        when(ai.isAvailable()).thenReturn(false);
        assertThat(service.processBatch()).isZero();
        verify(repository).claimRefresh(5,60);
        verify(repository,never()).claim(anyInt(),anyLong());
        verifyNoInteractions(storage);
    }

    @Test
    void noPhotoDoesNotCallStorageAndExtractsTextAttributes() {
        Job job = job(false);
        stubJobs(job);
        when(ai.extractAttributes(job.text())).thenReturn(Optional.of(textResult()));
        assertThat(service.processBatch()).isEqualTo(1);
        verifyNoInteractions(storage);
        verify(repository).completeText(eq(job), any(), eq(TextPipeline.expected(models)));
        verify(repository).release(job);
    }

    @Test
    void textAndStatusWriteFailuresDoNotDiscardSuccessfulImage() {
        Job job = job(true);
        stubJobs(job);
        when(ai.extractAttributes(anyString())).thenThrow(new IllegalStateException("model unavailable"));
        doThrow(new IllegalStateException("temporary database error")).when(repository).fail(eq(job), eq(Modality.TEXT), anyInt(), anyLong(), anyString());
        byte[] bytes = new byte[]{1, 2, 3};
        when(storage.readImage(job.imageUrl(), indexing.getMaxImageBytes())).thenReturn(new StoredImage(bytes, "image/png"));
        when(ai.embedImage(bytes, "image/png")).thenReturn(Optional.of(imageResult()));
        assertThat(service.processBatch()).isEqualTo(1);
        verify(repository).completeImage(eq(job), any(), eq(ImagePipeline.expected(models)));
        verify(repository, never()).completeText(eq(job), any(), any());
    }

    @Test
    void corruptImageDoesNotDiscardSuccessfulText() {
        Job job = job(true);
        stubJobs(job);
        when(ai.extractAttributes(anyString())).thenReturn(Optional.of(textResult()));
        when(storage.readImage(anyString(), anyLong())).thenThrow(new IllegalArgumentException("invalid image"));
        service.processBatch();
        verify(repository).completeText(eq(job), any(), any());
        verify(repository).fail(job, Modality.IMAGE, 3, 60, "IMAGE_EMBEDDING_FAILED");
        verify(ai, never()).embedImage(any(), anyString());
    }

    @Test
    void batchSizeBoundsEvenAnEndlessQueue() {
        Job job = job(false);
        when(ai.isAvailable()).thenReturn(true);
        when(repository.claim(anyInt(), anyLong())).thenReturn(Optional.of(job));
        when(ai.extractAttributes(anyString())).thenReturn(Optional.of(textResult()));
        indexing.setBatchSize(2);
        assertThat(service.processBatch()).isEqualTo(2);
        verify(repository, times(2)).claim(3, 900);
    }

    @Test
    void completionEventOnlyFollowsSuccessfulGuardedWrites() {
        Job job = job(false); stubJobs(job);
        when(ai.extractAttributes(anyString())).thenReturn(Optional.of(textResult()));
        when(repository.completeText(eq(job), any(), any())).thenReturn(true);
        Refresh refresh=new Refresh(job.key(),job.generation(),UUID.randomUUID(),1);
        when(repository.claimRefresh(5,60)).thenReturn(Optional.empty(),Optional.of(refresh),Optional.empty());
        service.processBatch();
        var order = inOrder(repository, events);
        order.verify(repository).completeText(eq(job), any(), any());
        order.verify(repository).release(job);
        order.verify(events).publishEvent(new ItemFeaturesChangedEvent(job.key(), job.generation(), refresh.token()));
        order.verify(repository).acknowledgeRefresh(refresh);
    }
    @Test
    void staleCompletionDoesNotPublishRefresh() {
        Job job = job(false); stubJobs(job);
        when(ai.extractAttributes(anyString())).thenReturn(Optional.of(textResult()));
        when(repository.completeText(eq(job), any(), any())).thenReturn(false);
        service.processBatch();
        verifyNoInteractions(events);
    }

    @Test
    void listenerFailureDoesNotAcknowledgeAndDeliveryWorksWithoutAi() {
        when(ai.isAvailable()).thenReturn(false);
        Refresh refresh=new Refresh(new Key(ItemType.LOST,1),1,UUID.randomUUID(),1);
        when(repository.claimRefresh(5,60)).thenReturn(Optional.of(refresh),Optional.empty());
        doThrow(new IllegalStateException("Redis unavailable")).when(events).publishEvent(any(ItemFeaturesChangedEvent.class));
        assertThat(service.processBatch()).isZero();
        verify(repository).failRefresh(refresh);
        verify(repository,never()).acknowledgeRefresh(any());
        verify(repository,never()).claim(anyInt(),anyLong());
    }

    private void stubJobs(Job job) {
        when(ai.isAvailable()).thenReturn(true);
        when(repository.claim(anyInt(), anyLong())).thenReturn(Optional.of(job), Optional.empty());
    }

    private Job job(boolean image) {
        return new Job(new Key(ItemType.LOST, 1), 1, UUID.randomUUID(), "검정 지갑\n도서관",
                image ? "/uploads/lost-items/test.png" : null, true, image);
    }

    private double[] vector() {
        double[] vector = new double[768]; vector[0] = 1; return vector;
    }

    private TextAttributesResult textResult() {
        return new TextAttributesResult(models.getTextModel(), models.getTextRevision(), models.getTextSchemaVersion(),
                models.getTextNormalizationVersion(), models.getTextInputVersion(), List.of(),
                List.of(new TextAttributesResult.Tag("color", "black")));
    }

    private EmbeddingResult imageResult() {
        return new EmbeddingResult(models.getImageModel(), models.getImageRevision(), models.getImageEncodingVersion(), vector());
    }
}
