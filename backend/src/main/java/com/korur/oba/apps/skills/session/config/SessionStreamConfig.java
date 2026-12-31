package com.korur.oba.apps.skills.session.config;

// 1. Framework-level
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.session.constant.SessionConstant;

/**
 * Purpose:
 * The scheduler of the heartbeats on the open session streams.
 *
 * Bigger picture:
 * The heartbeat keeps an idle session stream open through proxies that close a silent connection.
 * On the shared scheduler thread it would wait behind any slow scheduled job and could miss a proxy
 * idle timeout, so it gets a thread of its own. The other scheduled jobs keep the default scheduler.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Configuration
public class SessionStreamConfig {

    /**
     * Purpose:
     * Builds the one-thread scheduler that {@link com.korur.oba.apps.skills.session.service.impl.SessionLiveServiceImpl#sendHeartbeats()}
     * runs on, found by its name.
     *
     * Bigger picture:
     * Not a default candidate, so it is never injected by type and is not picked up as the scheduler
     * of the other {@link org.springframework.scheduling.annotation.Scheduled} jobs.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the heartbeat scheduler, one thread
     */
    @Bean(name = SessionConstant.STREAM_HEARTBEAT_SCHEDULER_BEAN_NAME, defaultCandidate = false)
    public ThreadPoolTaskScheduler sessionStreamHeartbeatTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix(SessionConstant.STREAM_HEARTBEAT_THREAD_PREFIX);
        scheduler.setRemoveOnCancelPolicy(true);
        return scheduler;
    }
}
