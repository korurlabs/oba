package com.korur.oba.apps.skills.session.config;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

// 3. Java SDK
import java.lang.reflect.Method;

// 4. Internal
import com.korur.oba.apps.skills.session.constant.SessionConstant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the heartbeat scheduler of the session stream: one thread of its own, found by name only, so
 * that a slow job on the default scheduler cannot delay the heartbeats and no other job runs on it.
 */
@DisplayName("Configuring the session stream scheduler")
class SessionStreamConfigUnitTest {

    @Nested
    @DisplayName("sessionStreamHeartbeatTaskScheduler")
    class SessionStreamHeartbeatTaskScheduler {

        @Test
        @DisplayName("The heartbeat scheduler runs on exactly one thread")
        void scheduler_hasOneThread() {
            // Arrange: the configuration.
            SessionStreamConfig config = new SessionStreamConfig();

            // Act: build the scheduler.
            ThreadPoolTaskScheduler scheduler = config.sessionStreamHeartbeatTaskScheduler();

            // Assert: a pool of one.
            assertThat(scheduler.getPoolSize()).isEqualTo(1);
        }

        @Test
        @DisplayName("The heartbeat thread is named so that it can be told apart in a thread dump")
        void scheduler_usesTheHeartbeatThreadPrefix() {
            // Arrange: the configuration.
            SessionStreamConfig config = new SessionStreamConfig();

            // Act: build the scheduler.
            ThreadPoolTaskScheduler scheduler = config.sessionStreamHeartbeatTaskScheduler();

            // Assert: the prefix is the shared constant.
            assertThat(scheduler.getThreadNamePrefix()).isEqualTo(SessionConstant.STREAM_HEARTBEAT_THREAD_PREFIX);
        }

        @Test
        @DisplayName("The bean is found by name and is never a default candidate for injection by type")
        void bean_isNamedAndNotADefaultCandidate() throws NoSuchMethodException {
            // Arrange: the factory method.
            Method factory = SessionStreamConfig.class.getMethod("sessionStreamHeartbeatTaskScheduler");

            // Act: read its bean declaration.
            Bean declaration = factory.getAnnotation(Bean.class);

            // Assert: the bean name constant, and not a default candidate.
            assertThat(declaration.name()).containsExactly(SessionConstant.STREAM_HEARTBEAT_SCHEDULER_BEAN_NAME);
            assertThat(declaration.defaultCandidate()).isFalse();
        }
    }
}
