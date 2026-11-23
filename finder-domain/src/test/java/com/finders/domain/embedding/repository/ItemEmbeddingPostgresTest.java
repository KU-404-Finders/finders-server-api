package com.finders.domain.embedding.repository;

import com.finders.domain.embedding.domain.ItemEmbedding.ItemType;
import com.finders.domain.embedding.domain.ItemEmbedding.Job;
import com.finders.domain.embedding.domain.ItemEmbedding.Key;
import com.finders.domain.embedding.domain.ItemEmbedding.Modality;
import com.finders.external.ai.EmbeddingResult;
import com.finders.external.ai.AiInferenceClient;
import com.finders.external.ai.AiProperties;
import com.finders.external.ai.AiClientConfig;
import com.finders.external.storage.ObjectStorageService;
import com.finders.external.storage.LocalObjectStorageService;
import com.finders.external.storage.StorageProperties;
import com.finders.domain.embedding.config.EmbeddingIndexProperties;
import com.finders.domain.embedding.service.ItemEmbeddingService;
import com.finders.domain.embedding.domain.TextPipeline;
import com.finders.domain.embedding.domain.ImagePipeline;
import com.finders.domain.embedding.domain.FeatureSnapshot;
import com.finders.external.ai.TextAttributesResult;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.context.ApplicationEventPublisher;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DelegatingDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.net.URI;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.lang.reflect.Proxy;
import java.lang.reflect.InvocationTargetException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

/** Opt-in: dedicated local PostgreSQL 17 + pgvector; no Docker or model download in ordinary CI. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "FEATURE_TEST_JDBC_URL", matches = "jdbc:postgresql:.*")
class ItemEmbeddingPostgresTest {
    private static final TextPipeline TEXT = TextPipeline.expected(new AiProperties());
    private static final ImagePipeline IMAGE = ImagePipeline.expected(new AiProperties());
    private static final Key LOST = new Key(ItemType.LOST, 1);
    private DriverManagerDataSource admin;
    private DriverManagerDataSource dataSource;
    private JdbcClient jdbc;
    private ItemEmbeddingRepository repository;
    private String schema;

    @BeforeAll
    void createIsolatedSchemaAndApplyActualMigration() throws Exception {
        String url = System.getenv("FEATURE_TEST_JDBC_URL");
        String user = System.getenv().getOrDefault("FEATURE_TEST_JDBC_USER", "postgres");
        String password = System.getenv().getOrDefault("FEATURE_TEST_JDBC_PASSWORD", "postgres");
        admin = new DriverManagerDataSource(url, user, password);
        schema = "embedding_test_" + UUID.randomUUID().toString().replace("-", "");
        JdbcClient adminJdbc = JdbcClient.create(admin);
        adminJdbc.sql("CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA public").update();
        adminJdbc.sql("CREATE SCHEMA " + schema).update();
        dataSource = new DriverManagerDataSource(url + (url.contains("?") ? "&" : "?")
                + "currentSchema=" + schema + ",public", user, password);
        jdbc = JdbcClient.create(dataSource);
        for (String table : new String[]{"lost_items", "found_items"}) {
            jdbc.sql("CREATE TABLE " + table + " (id bigint PRIMARY KEY, title text NOT NULL, kind text NOT NULL, "
                    + "content text NOT NULL, image_url text, item_status text NOT NULL, building_name text)").update();
        }
        jdbc.sql("INSERT INTO lost_items VALUES (999,'기존 글','지갑','마이그레이션 이전 글',null,'SEARCHING',null)").update();
        Path project = Path.of("").toAbsolutePath();
        while (!Files.exists(project.resolve("finder-app/src/main/resources/db/features-migration/V1__item_features.sql"))) {
            project = project.getParent();
            if (project == null) throw new IllegalStateException("Cannot find actual embedding migration");
        }
        try (Connection connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.execute(Files.readString(project.resolve("finder-app/src/main/resources/db/features-migration/V1__item_features.sql")));
            statement.execute(Files.readString(project.resolve("finder-app/src/main/resources/db/features-migration/V2__durable_feature_refresh.sql")));
            statement.execute(Files.readString(project.resolve("finder-app/src/main/resources/db/features-migration/V3__match_notification_source.sql")));
        }
        repository = new ItemEmbeddingRepository(jdbc, JsonMapper.builder().build());
        assertThat(jdbc.sql("SELECT count(*) FROM item_search_documents").query(Integer.class).single()).isZero();
        assertThat(repository.claim(3, 900)).isEmpty(); // Migration must never auto-backfill historical posts.
    }

    @AfterAll
    void dropOnlyThisTestSchema() {
        if (admin != null && schema != null) JdbcClient.create(admin).sql("DROP SCHEMA " + schema + " CASCADE").update();
    }

    @BeforeEach
    void cleanFixtures() {
        jdbc.sql("TRUNCATE lost_items, found_items, item_search_documents").update();
    }

    @Test
    void postEditsEnableNotificationsButOperatorReindexDoesNot() {
        insert("lost_items", 18L, null);
        assertThat(jdbc.sql("SELECT notify_matches FROM item_search_documents WHERE item_id=18")
                .query(Boolean.class).single()).isTrue();
        jdbc.sql("SELECT request_item_features('LOST',18)").query(Boolean.class).single();
        assertThat(jdbc.sql("SELECT notify_matches FROM item_search_documents WHERE item_id=18")
                .query(Boolean.class).single()).isFalse();
        jdbc.sql("UPDATE lost_items SET title='edited' WHERE id=18").update();
        assertThat(jdbc.sql("SELECT notify_matches FROM item_search_documents WHERE item_id=18")
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void sourceTransactionMustCommitBeforeItCanBeClaimedAndRollbackLeavesNothing() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.executeUpdate("INSERT INTO lost_items VALUES (1,'지갑','지갑','도서관에서 분실',null,'SEARCHING','구조화된 위치')");
                assertThat(repository.claim(3, 900)).isEmpty();
            }
            connection.rollback();
        }
        assertThat(jdbc.sql("SELECT count(*) FROM item_search_documents").query(Integer.class).single()).isZero();
        insert("lost_items", 1, null);
        assertThat(repository.claim(3, 900)).isPresent();
    }

    @Test
    void sameNumericIdsAreIndependentAndMissingPhotoIsAbsent() {
        insert("lost_items", 1, null);
        insert("found_items", 1, "/uploads/found-items/a.jpg");
        assertThat(jdbc.sql("SELECT count(*) FROM item_search_documents").query(Integer.class).single()).isEqualTo(2);
        Job lost = claimLost();
        assertThat(lost.key()).isEqualTo(LOST);
        assertThat(lost.text()).isEqualTo("지갑\n도서관에서 분실");
        assertThat(lost.imageRequested()).isFalse();
        assertThat(state("image")).isEqualTo("ABSENT");
        assertThat(jdbc.sql("SELECT image_embedding IS NULL FROM item_search_documents WHERE item_type='LOST'").query(Boolean.class).single()).isTrue();
    }

    @Test
    void successfulImageSurvivesTextFailureAndRetryOnlyClaimsText() {
        insert("lost_items", 1, "/uploads/lost-items/a.jpg");
        Job job = repository.claim(3, 900).orElseThrow();
        repository.fail(job, Modality.TEXT, 3, 1, "TEXT_EMBEDDING_FAILED");
        assertThat(repository.completeImage(job, vector(IMAGE, 0), IMAGE)).isTrue();
        repository.release(job);
        assertThat(state("text")).isEqualTo("RETRY");
        assertThat(state("image")).isEqualTo("READY");
        assertThat(snapshot().imageAvailable()).isTrue();
        jdbc.sql("UPDATE item_search_documents SET text_next_attempt_at = now() - interval '1 second'").update();
        Job retry = repository.claim(3, 900).orElseThrow();
        assertThat(retry.textRequested()).isTrue();
        assertThat(retry.imageRequested()).isFalse();
        repository.completeText(retry, textResult(), TEXT);
        assertThat(state("image")).isEqualTo("READY");
    }

    @Test
    void editsInvalidateOldWorkAndPhotoRemovalIsDistinctFromImageFailure() {
        insert("lost_items", 1, "/uploads/lost-items/a.jpg");
        Job old = repository.claim(3, 900).orElseThrow();
        jdbc.sql("UPDATE lost_items SET title='새 제목', image_url='/uploads/lost-items/b.jpg' WHERE id=1").update();
        assertThat(repository.completeText(old, textResult(), TEXT)).isFalse();
        assertThat(repository.completeImage(old, vector(IMAGE, 0), IMAGE)).isFalse();
        Job current = repository.claim(3, 900).orElseThrow();
        assertThat(current.generation()).isGreaterThan(old.generation());
        repository.completeText(current, textResult(), TEXT);
        repository.fail(current, Modality.IMAGE, 3, 1, "IMAGE_EMBEDDING_FAILED");
        repository.release(current);
        assertThat(state("image")).isEqualTo("RETRY");
        jdbc.sql("UPDATE lost_items SET image_url = NULL WHERE id=1").update();
        assertThat(state("image")).isEqualTo("ABSENT");
        assertThat(state("text")).isEqualTo("READY");
        assertThat(snapshot().textAvailable()).isTrue();
        assertThat(snapshot().imageAvailable()).isFalse();
    }

    @Test
    void deleteAndDeleteReinsertCannotBeResurrectedByAnOldWorker() {
        insert("lost_items", 1, null);
        Job old = repository.claim(3, 900).orElseThrow();
        jdbc.sql("DELETE FROM lost_items WHERE id=1").update();
        assertThat(repository.completeText(old, textResult(), TEXT)).isFalse();
        assertThat(jdbc.sql("SELECT request_item_features('LOST',1)").query(Boolean.class).single()).isFalse();
        assertThat(jdbc.sql("SELECT count(*) FROM item_search_documents").query(Integer.class).single()).isZero();
        insert("lost_items", 1, null);
        Job replacement = repository.claim(3, 900).orElseThrow();
        assertThat(replacement.generation()).isGreaterThan(old.generation());
        assertThat(repository.completeText(old, textResult(), TEXT)).isFalse();
    }

    @Test
    void endedSearchIsExcludedImmediatelyAndCannotAcceptInFlightResult() {
        insert("lost_items", 1, null);
        Job old = repository.claim(3, 900).orElseThrow();
        jdbc.sql("UPDATE lost_items SET item_status='RETURNED' WHERE id=1").update();
        assertThat(repository.completeText(old, textResult(), TEXT)).isFalse();
        assertThat(repository.claim(3, 900)).isEmpty();
        assertThat(repository.loadFeatures(ItemType.LOST, List.of(1L), TEXT, IMAGE)).isEmpty();
    }

    @Test
    void inferenceOwnsNoDatabaseConnectionAndAnEditDuringInferenceWins() {
        insert("lost_items", 1, null);
        AtomicInteger openConnections = new AtomicInteger();
        var countingDataSource = new DelegatingDataSource(dataSource) {
            @Override
            public Connection getConnection() throws SQLException {
                Connection connection = super.getConnection();
                openConnections.incrementAndGet();
                return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class[]{Connection.class}, (proxy, method, args) -> {
                    try {
                        Object result = method.invoke(connection, args);
                        if (method.getName().equals("close")) openConnections.decrementAndGet();
                        return result;
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                });
            }
        };
        AiProperties models = new AiProperties();
        AiInferenceClient ai = mock(AiInferenceClient.class);
        when(ai.isAvailable()).thenReturn(true);
        when(ai.extractAttributes(anyString())).thenAnswer(call -> {
            assertThat(openConnections.get()).isZero();
            // A source transaction can acquire the row while the HTTP inference is still running.
            try (Connection connection = dataSource.getConnection(); var statement = connection.createStatement()) {
                statement.execute("SET lock_timeout = '1s'");
                statement.executeUpdate("UPDATE lost_items SET title='추론 중 수정' WHERE id=1");
            }
            double[] vector = new double[768]; vector[0] = 1;
            return Optional.of(textResult());
        });
        EmbeddingIndexProperties settings = new EmbeddingIndexProperties();
        settings.setBatchSize(1);
        var worker = new ItemEmbeddingService(new ItemEmbeddingRepository(JdbcClient.create(countingDataSource), JsonMapper.builder().build()),
                ai, mock(ObjectStorageService.class), settings, models, mock(ApplicationEventPublisher.class));
        assertThat(worker.processBatch()).isEqualTo(1);
        assertThat(openConnections.get()).isZero();
        assertThat(state("text")).isEqualTo("PENDING");
        assertThat(jdbc.sql("SELECT match_text FROM item_search_documents").query(String.class).single()).contains("추론 중 수정");
    }

    @Test
    void restartRecoveryUsesNewLeaseAndAttemptsAreBounded() {
        insert("lost_items", 1, null);
        Job first = repository.claim(2, 900).orElseThrow();
        assertThat(repository.claim(2, 900)).isEmpty();
        expireLease();
        Job second = repository.claim(2, 900).orElseThrow();
        assertThat(second.lease()).isNotEqualTo(first.lease());
        assertThat(repository.completeText(first, textResult(), TEXT)).isFalse();
        expireLease();
        assertThat(repository.expireExhausted(2, 5)).isEqualTo(1);
        assertThat(state("text")).isEqualTo("FAILED");
        assertThat(repository.claim(2, 900)).isEmpty();
        assertThat(jdbc.sql("SELECT request_item_features('LOST',1)").query(Boolean.class).single()).isTrue();
        assertThat(repository.claim(2, 900)).isPresent();
    }

    @Test
    void emptyTagsAndMismatchedPipelineAreUnavailableWhileImageRemainsAvailable() {
        insert("lost_items",1,"/uploads/lost-items/a.jpg");
        Job job=repository.claim(3,900).orElseThrow();
        repository.completeText(job,new TextAttributesResult(TEXT.model(),TEXT.revision(),TEXT.schemaVersion(),
                TEXT.normalizationVersion(),TEXT.inputVersion(),List.of(),List.of()),TEXT);
        repository.completeImage(job,vector(IMAGE,0),IMAGE); repository.release(job);
        assertThat(state("text")).isEqualTo("READY");
        assertThat(snapshot().textAvailable()).isFalse();
        assertThat(snapshot().imageAvailable()).isTrue();
        assertThat(snapshot().imageVector()).hasSize(768);
        jdbc.sql("SELECT request_item_features('LOST',1)").query(Boolean.class).single();
        job=repository.claim(3,900).orElseThrow();
        repository.completeText(job,textResult(),TEXT);
        repository.completeImage(job,vector(IMAGE,0),IMAGE); repository.release(job);
        for(String column:List.of("text_model","text_revision","text_schema_version","text_normalization_version","text_input_version")) {
            String original=jdbc.sql("SELECT "+column+" FROM item_search_documents").query(String.class).single();
            jdbc.sql("UPDATE item_search_documents SET "+column+"='old'").update();
            assertThat(snapshot().textAvailable()).isFalse();
            assertThat(snapshot().imageAvailable()).isTrue();
            jdbc.sql("UPDATE item_search_documents SET "+column+"=:original").param("original",original).update();
        }
        assertThat(snapshot().textAvailable()).isTrue();
        for(String column:List.of("image_model","image_revision","image_encoding_version")) {
            String original=jdbc.sql("SELECT "+column+" FROM item_search_documents").query(String.class).single();
            jdbc.sql("UPDATE item_search_documents SET "+column+"='old'").update();
            assertThat(snapshot().imageAvailable()).isFalse();
            assertThat(snapshot().textAvailable()).isTrue();
            jdbc.sql("UPDATE item_search_documents SET "+column+"=:original").param("original",original).update();
        }
        assertThat(jdbc.sql("SELECT jsonb_typeof(normalized_tags) FROM item_search_documents").query(String.class).single()).isEqualTo("array");
        assertThat(jdbc.sql("SELECT 1-(image_embedding <=> image_embedding) FROM item_search_documents").query(Double.class).single()).isEqualTo(1.0);
    }
    @Test
    void refreshSurvivesRestartRetriesAreBoundedAndStaleAcksCannotEraseNewWork() {
        insert("lost_items",1,null);
        Job job=repository.claim(3,900).orElseThrow();
        repository.completeText(job,textResult(),TEXT);repository.release(job);
        var first=repository.claimRefresh(2,1).orElseThrow();
        assertThat(repository.claimRefresh(2,1)).isEmpty();
        // Simulate restart after publication was interrupted and before acknowledgement.
        jdbc.sql("UPDATE item_search_documents SET feature_refresh_next_at=now()-interval '1 second'").update();
        var retry=repository.claimRefresh(2,1).orElseThrow();
        assertThat(retry.attempt()).isEqualTo(2);
        assertThat(repository.acknowledgeRefresh(first)).isFalse();
        repository.failRefresh(retry);
        jdbc.sql("UPDATE item_search_documents SET feature_refresh_next_at=now()-interval '1 second'").update();
        assertThat(repository.claimRefresh(2,1)).isEmpty();
        assertThat(jdbc.sql("SELECT feature_refresh_error FROM item_search_documents").query(String.class).single()).isEqualTo("MATCH_REFRESH_FAILED");
        // New source/result gets a fresh token and retry budget. Old ACKs cannot clear it.
        jdbc.sql("UPDATE lost_items SET title='수정' WHERE id=1").update();
        job=repository.claim(3,900).orElseThrow();
        repository.completeText(job,textResult(),TEXT);repository.release(job);
        assertThat(repository.acknowledgeRefresh(retry)).isFalse();
        var newest=repository.claimRefresh(2,1).orElseThrow();
        assertThat(newest.attempt()).isEqualTo(1);
        assertThat(repository.acknowledgeRefresh(newest)).isTrue();
        assertThat(repository.claimRefresh(2,1)).isEmpty();
        jdbc.sql("DELETE FROM lost_items WHERE id=1").update();
        assertThat(repository.acknowledgeRefresh(newest)).isFalse();
        assertThat(repository.claimRefresh(2,1)).isEmpty();
    }

    private FeatureSnapshot snapshot() { return repository.loadFeatures(ItemType.LOST,List.of(1L),TEXT,IMAGE).get(1L); }
    private TextAttributesResult textResult() {
        return new TextAttributesResult(TEXT.model(),TEXT.revision(),TEXT.schemaVersion(),TEXT.normalizationVersion(),
                TEXT.inputVersion(),List.of(new TextAttributesResult.Entity("object","지갑",0,2,0.9)),
                List.of(new TextAttributesResult.Tag("object","지갑")));
    }

    private void insert(String table, long id, String image) {
        jdbc.sql("INSERT INTO " + table + " VALUES (:id,'지갑','지갑','도서관에서 분실',:image,'SEARCHING','구조화된 위치')")
                .param("id", id).param("image", image, java.sql.Types.VARCHAR).update();
    }

    private String state(String modality) {
        return jdbc.sql("SELECT " + modality + "_status FROM item_search_documents WHERE item_type='LOST' AND item_id=1")
                .query(String.class).single();
    }

    private Job claimLost() {
        // Ignore the FOUND fixture without changing the source semantics being tested.
        jdbc.sql("UPDATE item_search_documents SET lease_until=now()+interval '1 hour',lease_token=:lease WHERE item_type='FOUND'")
                .param("lease", UUID.randomUUID()).update();
        return repository.claim(3, 900).orElseThrow();
    }

    private void expireLease() {
        jdbc.sql("UPDATE item_search_documents SET lease_until=now()-interval '1 second'").update();
    }

    private EmbeddingResult vector(ImagePipeline fingerprint, int index) {
        double[] vector = new double[768];
        vector[index] = 1;
        return new EmbeddingResult(fingerprint.model(), fingerprint.revision(), fingerprint.encodingVersion(), vector);
    }
}
