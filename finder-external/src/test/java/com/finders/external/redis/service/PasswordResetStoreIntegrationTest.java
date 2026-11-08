package com.finders.external.redis.service;

import com.finders.common.exception.PasswordResetRateLimitException;
import org.junit.jupiter.api.*;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 테스트 전용 Redis 프로세스만 사용하며 개발/운영 Redis 및 데이터에 접속하지 않는다. */
class PasswordResetStoreIntegrationTest {
    private static Process process;
    private static LettuceConnectionFactory factory;
    private static StringRedisTemplate redis;
    private PasswordResetStore store;
    private final String selector = PasswordResetSecrets.fingerprint("student@konkuk.ac.kr");
    private static final Duration TTL = Duration.ofMinutes(5);

    @BeforeAll
    static void startRedis() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) { port = socket.getLocalPort(); }
        String binary = System.getenv().getOrDefault("PASSWORD_RESET_REDIS_SERVER", "redis-server");
        try {
            process = new ProcessBuilder(binary, "--bind", "127.0.0.1", "--port", Integer.toString(port),
                    "--save", "", "--appendonly", "no")
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException exception) {
            assumeTrue(false, "redis-server가 필요합니다. PASSWORD_RESET_REDIS_SERVER에 실행 파일 경로를 설정하세요.");
        }
        factory = new LettuceConnectionFactory("127.0.0.1", port);
        factory.afterPropertiesSet();
        redis = new StringRedisTemplate(factory);
        await().atMost(Duration.ofSeconds(10)).ignoreExceptions().until(() -> {
            try (var connection = factory.getConnection()) { return "PONG".equals(connection.ping()); }
        });
    }

    @AfterAll
    static void stopRedis() throws Exception {
        if (factory != null) factory.destroy();
        if (process != null) {
            process.destroy();
            if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroyForcibly();
        }
    }

    @BeforeEach
    void prepare() {
        try (var connection = factory.getConnection()) { connection.serverCommands().flushDb(); }
        store = new PasswordResetStore(factory);
    }

    private void issue() {
        store.start(selector, "generation", TTL);
        assertThat(store.issueCode(selector, "generation", "student@konkuk.ac.kr", "codeHash", TTL)).isTrue();
    }

    @Test
    void codeAndTokenCanEachBeUsedOnlyOnceUnderConcurrentRequests() throws Exception {
        issue();
        List<Boolean> verifications = simultaneously(() ->
                store.verifyAndIssueToken(selector, "codeHash", true, "tokenHash", TTL));
        assertThat(verifications.stream().filter(Boolean::booleanValue).count()).isOne();
        List<String> confirmations = simultaneously(() -> store.consumeToken(selector, "tokenHash"));
        assertThat(confirmations.stream().filter("student@konkuk.ac.kr"::equals).count()).isOne();
    }

    @Test
    void fifthWrongCodeInvalidatesChallengeEvenWhenRequestsRace() throws Exception {
        issue();
        simultaneously(() -> store.verifyAndIssueToken(selector, "codeHash", false, "tokenHash", TTL));
        assertThat(store.codeHash(selector)).isNull();
        assertThat(store.verifyAndIssueToken(selector, "codeHash", true, "tokenHash", TTL)).isFalse();
    }

    @Test
    void resendInvalidatesTokenAndStaleMailWorkersCannotOverwriteNewCode() {
        issue();
        assertThat(store.verifyAndIssueToken(selector, "codeHash", true, "oldToken", TTL)).isTrue();
        store.start(selector, "newGeneration", TTL);
        assertThat(store.consumeToken(selector, "oldToken")).isNull();
        assertThat(store.issueCode(selector, "generation", "student@konkuk.ac.kr", "stale", TTL)).isFalse();
        assertThat(store.issueCode(selector, "newGeneration", "student@konkuk.ac.kr", "fresh", TTL)).isTrue();
        store.cancel(selector, "generation");
        assertThat(store.codeHash(selector)).isEqualTo("fresh");
        assertThat(store.verifyAndIssueToken(selector, "stale", true, "token", TTL)).isFalse();
        assertThat(store.codeHash(selector)).isEqualTo("fresh");
    }

    @Test
    void expiredCodeAndTokenCannotBeUsed() {
        issue();
        redis.expire("PWD_RESET:STATE:" + selector, Duration.ofMillis(1));
        await().atMost(Duration.ofSeconds(2)).untilAsserted(() -> assertThat(store.codeHash(selector)).isNull());
        assertThat(store.verifyAndIssueToken(selector, "codeHash", true, "tokenHash", TTL)).isFalse();
        issue();
        assertThat(store.verifyAndIssueToken(selector, "codeHash", true, "tokenHash", Duration.ofSeconds(1))).isTrue();
        await().atMost(Duration.ofSeconds(3)).untilAsserted(() ->
                assertThat(redis.hasKey("PWD_RESET:STATE:" + selector)).isFalse());
        assertThat(store.consumeToken(selector, "tokenHash")).isNull();
    }

    @Test
    void requestLimitIsAtomicAndHasAnExpiry() throws Exception {
        List<Boolean> results = simultaneously(() -> {
            try { store.checkLimit("test", 1, Duration.ofSeconds(1)); return true; }
            catch (PasswordResetRateLimitException exception) {
                assertThat(exception.getRetryAfterSeconds()).isPositive();
                return false;
            }
        });
        assertThat(results.stream().filter(Boolean::booleanValue).count()).isOne();
        await().atMost(Duration.ofSeconds(3)).untilAsserted(() ->
                assertThat(redis.hasKey("PWD_RESET:LIMIT:test")).isFalse());
        assertThatCode(() -> store.checkLimit("test", 1, Duration.ofSeconds(1))).doesNotThrowAnyException();
    }

    @Test
    void deletingRefreshTokenPreventsAnInFlightReissueFromRestoringIt() {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(factory);
        template.setKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(new StringRedisSerializer());
        template.afterPropertiesSet();
        RedisService tokens = new RedisService(template);
        tokens.setValues("RT:test", "old", TTL);
        assertThat(tokens.getValues("RT:test")).isEqualTo("old");
        tokens.deleteValues("RT:test");
        assertThat(tokens.replaceIfMatches("RT:test", "old", "new", TTL)).isFalse();
        assertThat(tokens.getValues("RT:test")).isNull();
        tokens.setValues("RT:test", "old", TTL);
        assertThat(tokens.replaceIfMatches("RT:test", "old", "new", TTL)).isTrue();
        assertThat(tokens.replaceIfMatches("RT:test", "old", "other", TTL)).isFalse();
    }

    @Test
    void incorrectTokenDoesNotConsumeCorrectToken() {
        issue();
        store.verifyAndIssueToken(selector, "codeHash", true, "correct", TTL);
        assertThat(store.consumeToken(selector, "wrong")).isNull();
        assertThat(store.consumeToken(selector, "correct")).isEqualTo("student@konkuk.ac.kr");
    }

    private <T> List<T> simultaneously(Callable<T> operation) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(8)) {
            List<Future<T>> tasks = IntStream.range(0, 8).mapToObj(index -> executor.submit(() -> {
                start.await();
                return operation.call();
            })).toList();
            start.countDown();
            var results = new java.util.ArrayList<T>();
            for (Future<T> task : tasks) results.add(task.get(10, TimeUnit.SECONDS));
            return results;
        }
    }
}
