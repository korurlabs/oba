package com.korur.oba.connect.inbox.config;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

// 3. Java SDK
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadPoolExecutor;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.inbox.constant.config.InboxConfigLogConstant.EXECUTOR_REJECTED;

@ExtendWith(MockitoExtension.class)
class InboxConfigUnitTest {

    @Mock
    private LoggingService loggingService;

    private ThreadPoolTaskExecutor executor;

    @AfterEach
    void tearDown() {
        executor.shutdown();
    }

    @Nested
    @DisplayName("Inbox executor")
    class InboxExecutor {

        @Test
        @DisplayName("The inbox executor runs two to four threads named inbox- with a queue of five hundred")
        void defaultBean_hasCoreTwoMaxFourQueueFiveHundred() {
            // Arrange: the configuration as the application builds it.
            InboxConfig config = new InboxConfig(loggingService);

            // Act: the executor bean is created.
            executor = (ThreadPoolTaskExecutor) config.inboxExecutor();

            // Assert: the pool stays within its share of the connections.
            assertThat(executor.getCorePoolSize()).isEqualTo(2);
            assertThat(executor.getMaxPoolSize()).isEqualTo(4);
            assertThat(executor.getQueueCapacity()).isEqualTo(500);
            assertThat(executor.getThreadNamePrefix()).isEqualTo("inbox-");
        }

        @Test
        @DisplayName("A notification refused by a full queue is logged at error and fails nobody")
        void queueFull_logsTheDroppedTaskAtError() {
            // Arrange: the executor and the handler it calls when the queue is full.
            executor = (ThreadPoolTaskExecutor) new InboxConfig(loggingService).inboxExecutor();
            ThreadPoolExecutor pool = executor.getThreadPoolExecutor();
            RejectedExecutionHandler handler = pool.getRejectedExecutionHandler();

            // Act and Assert: a refused notification throws nothing back to the producer.
            assertThatCode(() -> handler.rejectedExecution(() -> { }, pool)).doesNotThrowAnyException();

            // Assert: the drop is logged with the queue capacity.
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.CONFIG), eq(EXECUTOR_REJECTED), eq(500));
        }
    }
}
