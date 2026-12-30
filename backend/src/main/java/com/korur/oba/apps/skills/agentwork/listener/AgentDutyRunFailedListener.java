package com.korur.oba.apps.skills.agentwork.listener;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.constant.listener.AgentRunListenerLogConstant;
import com.korur.oba.apps.skills.agentwork.enums.AgentDutyRunFailure;
import com.korur.oba.apps.skills.agentwork.event.AgentDutyRunFailedEvent;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.service.DutyQueryService;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.event.AgentDutyNoticeRequestedEvent;

/**
 * Purpose:
 * Publishes the notice that tells the person named for a duty that a run of the duty failed.
 *
 * Bigger picture:
 * The notice is posted inside the publisher's call and joins an open transaction. So this listener runs after the
 * commit that ended the run and on the routine executor, where no transaction is open: the end is stored, its locks
 * are released, and a notice that fails cannot undo it.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@Component
@RequiredArgsConstructor
public class AgentDutyRunFailedListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentDutyRunFailedListener.class);

    private final DutyQueryService dutyQueryService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Asks for one notice that mentions the duty's named person and says how the run failed.
     *
     * Bigger picture:
     * The person is read now, so a duty that got another named person since the run ended tells the new one. A notice
     * that cannot be sent is logged with the run id and not tried again.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param event the duty run whose failed end has committed
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDutyRunFailed(AgentDutyRunFailedEvent event) {
        try {
            // Give every log line of this notice the same new request id and the duty's organization.
            LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
            LoggingMdc.putManaged(LoggingConstant.KEY_ORGANIZATION_ID, event.organizationId().toString());
            // Record which run the notice is about, so a notice that never shows can be traced.
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.DUTY_NOTICE_PUBLISHING,
                    event.runId(), event.dutyId(), event.failure());
            // The text says how the run failed and nothing of what the duty does.
            String noticeText = selectNoticeText(event.failure());
            // The duty names the person to tell.
            Duty duty = dutyQueryService.findDuty(event.organizationId(), event.dutyId()).orElse(null);
            // Tell the named person, as long as the duty is still there to name one.
            publishNotice(event, duty, noticeText);
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: the run's end has committed and stays, and a re-throw on the routine executor
            // would reach nobody. Project exceptions are logged here too, because a lost notice must show as an error
            // with its run id, and the checks that refuse a notice log only a warning, not always with the run.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.DUTY_NOTICE_FAILED,
                    failure, event.runId(), event.dutyId(), event.failure());
        } finally {
            // The executor reuses this thread, so its next task must not log under this notice's context.
            LoggingMdc.clearManagedContext();
        }
    }

    /** The text for the kind of failure. It has no default, so a new kind does not compile until it has a text. */
    private static String selectNoticeText(AgentDutyRunFailure failure) {
        return switch (failure) {
            case FAILED -> AgentRunConstant.DUTY_NOTICE_RUN_FAILED;
            case TIMED_OUT -> AgentRunConstant.DUTY_NOTICE_RUN_TIMED_OUT;
            case NEVER_STARTED -> AgentRunConstant.DUTY_NOTICE_RUN_NEVER_STARTED;
        };
    }

    /** Publishes the notice for the duty's named person; a duty that is gone names nobody, which is logged. */
    private void publishNotice(AgentDutyRunFailedEvent event, Duty duty, String noticeText) {
        // Nobody else is told instead, so the log is the only place that shows the missing notice.
        if (duty == null) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.DUTY_NOTICE_DUTY_GONE,
                    event.runId(), event.dutyId(), event.failure());
            return;
        }
        applicationEventPublisher.publishEvent(new AgentDutyNoticeRequestedEvent(event.organizationId(),
                event.runId(), event.agentUserId(), noticeText, AgentRunConstant.NOTICE_LABEL_NAMED_PERSON,
                duty.getNamedUserId()));
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.DUTY_NOTICE_PUBLISHED,
                event.runId(), event.dutyId(), event.failure());
    }
}
