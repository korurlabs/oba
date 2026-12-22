package com.korur.oba.connect.inbox.config;

// 1. Framework-level
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.concurrent.Executor;

// 4. Internal
import com.korur.oba.connect.inbox.constant.InboxConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.inbox.constant.config.InboxConfigLogConstant.*;

/**
 * Configuration of inbox notification writing: the executor that inbox notifications are written on.
 */
@Configuration
@RequiredArgsConstructor
public class InboxConfig {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(InboxConfig.class);

    private static final int EXECUTOR_CORE_POOL_SIZE = 2;
    private static final int EXECUTOR_MAX_POOL_SIZE = 4;
    private static final int EXECUTOR_QUEUE_CAPACITY = 500;

    private final LoggingService loggingService;

    /**
     * Executor of inbox notification writes, so writing a notification never runs on a request thread.
     *
     * At most four threads, each holding one connection while it writes. They are added to a Hikari
     * pool of ten connections that is shared with the executors of AsyncConfig, PushConfig and
     * RoutineConfig, the realtime executor and the request threads, so a burst of notifications shows
     * as request latency while requests wait on Hikari, not as a refusal. When the queue is full the
     * notification is dropped and logged at error level instead of failing the producer, whose change
     * is already committed.
     *
     * @return the inbox executor
     */
    @Bean(name = InboxConstant.EXECUTOR_BEAN_NAME)
    public Executor inboxExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(EXECUTOR_CORE_POOL_SIZE);
        executor.setMaxPoolSize(EXECUTOR_MAX_POOL_SIZE);
        executor.setQueueCapacity(EXECUTOR_QUEUE_CAPACITY);
        executor.setThreadNamePrefix(InboxConstant.EXECUTOR_THREAD_PREFIX);
        executor.setRejectedExecutionHandler((task, pool) -> loggingService.error(LOG_PREFIX, LogLayer.CONFIG,
                EXECUTOR_REJECTED, EXECUTOR_QUEUE_CAPACITY));
        executor.initialize();
        return executor;
    }
}
