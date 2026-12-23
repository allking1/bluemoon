package com.project.bluemoon.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Executor cho listener {@code AFTER_COMMIT} cần transaction riêng.
 * Ở pha này request vẫn giữ kết nối DB cũ; mở {@code REQUIRES_NEW} ngay trên cùng luồng sẽ xin kết nối
 * thứ hai và làm cạn pool (deadlock) khi nhiều request commit cùng lúc.
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    public static final String AFTER_COMMIT_EXECUTOR = "afterCommitExecutor";

    private static final Logger log = LoggerFactory.getLogger(AsyncConfig.class);
    private static final int THREADS = 2;
    private static final int QUEUE_CAPACITY = 1000;
    private static final int SHUTDOWN_WAIT_SECONDS = 10;

    @Bean(AFTER_COMMIT_EXECUTOR)
    @ConditionalOnProperty(name = "bluemoon.async.enabled", havingValue = "true", matchIfMissing = true)
    public TaskExecutor afterCommitExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("after-commit-");
        executor.setCorePoolSize(THREADS);
        executor.setMaxPoolSize(THREADS);
        executor.setQueueCapacity(QUEUE_CAPACITY);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(SHUTDOWN_WAIT_SECONDS);
        // Không dùng CallerRunsPolicy: chạy lại trên luồng request sẽ tái tạo đúng lỗi cạn pool.
        executor.setRejectedExecutionHandler((task, pool) ->
                log.error("After-commit queue is full ({} tasks); a notification was dropped", QUEUE_CAPACITY));
        return executor;
    }

    /** Chạy tuần tự trên luồng gọi, dành cho test cần kết quả ngay sau khi request trả về. */
    @Bean(AFTER_COMMIT_EXECUTOR)
    @ConditionalOnProperty(name = "bluemoon.async.enabled", havingValue = "false")
    public TaskExecutor synchronousAfterCommitExecutor() {
        return new SyncTaskExecutor();
    }
}
