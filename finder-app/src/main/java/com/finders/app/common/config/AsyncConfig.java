package com.finders.app.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * Spring @Async 기능을 켜고, "매칭 전용" 스레드 풀을 등록하는 설정 클래스.
 *
 * HTTP 요청을 처리하는 Tomcat 스레드와 분리해서,
 * 무거운 매칭 계산이 API 응답을 막지 않게 합니다.
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    @Bean(name = "passwordResetMailExecutor")
    public ThreadPoolTaskExecutor passwordResetMailExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("password-reset-mail-");
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(100);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        return executor;
    }

    /**
     * @Async("matchJobExecutor") 가 이 Executor를 사용합니다.
     *
     * corePoolSize: 평소에 대기하는 워커 스레드 수
     * maxPoolSize:   바쁠 때 최대 늘릴 수 있는 스레드 수
     * queueCapacity: 스레드가 다 바쁠 때 대기열에 쌓을 작업 개수
     */
    @Bean(name = "matchJobExecutor")
    public Executor matchJobExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("match-job-");
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(100);
        executor.initialize();
        return executor;
    }
}
