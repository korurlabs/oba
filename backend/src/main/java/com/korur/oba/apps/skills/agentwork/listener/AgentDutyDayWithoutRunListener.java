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
import com.korur.oba.apps.skills.agentwork.event.AgentDutyDayWithoutRunEvent;
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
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
 * Publishes the notice that tells the person named for a duty that the duty had no run on a day.
 *
 * Bigger picture:
 * The notice is posted inside the publisher's call and joins an open transaction. So this listener runs after the
 * commit that asked for the notice and on the routine executor, where no transaction is open: a notice that fails
 * cannot undo what was committed or hold its locks.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
@Component
@RequiredArgsConstructor
public class AgentDutyDayWithoutRunListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentDutyDayWithoutRunListener.class);

    private final DutyQueryService dutyQueryService;
    private final DeliveryProposalProperties deliveryProposalProperties;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Asks for one notice that mentions the duty's named person and says on which day the duty had no run.
     *
     * Bigger picture:
     * The duty is read now, so a duty that was stopped or paused since the request tells nobody, and one that got
     * another named person tells the new one. A notice that cannot be sent is logged with the duty and the day and
     * not tried again.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @param event the committed request for the notice
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDayWithoutRun(AgentDutyDayWithoutRunEvent event) {
        try {
            // Give every log line of this notice the same new request id and the duty's organization.
            LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
            LoggingMdc.putManaged(LoggingConstant.KEY_ORGANIZATION_ID, event.organizationId().toString());
            // Record which duty and day the notice is about, so a notice that never shows can be traced.
            loggingService.observe(LOG_PREFIX, LogLayer.HANDLER,
                    AgentRunListenerLogConstant.DAY_WITHOUT_RUN_NOTICE_PUBLISHING, event.dutyId(), event.day(),
                    event.noticeId());
            // The duty says whether it still works and names the person to tell.
            Duty duty = dutyQueryService.findDuty(event.organizationId(), event.dutyId()).orElse(null);
            // Only a duty that still works needs somebody to look at the missing run.
            boolean dutyStillActive = isDutyStillActive(event, duty);
            // The duty's page is found under the web app's origin.
            String webOrigin = selectWebOrigin(deliveryProposalProperties.webUrl());
            // The text links the duty and says the day, and nothing of what the duty does.
            String noticeText = String.format(AgentRunConstant.DUTY_NOTICE_DAY_WITHOUT_RUN,
                    webOrigin + AgentRunConstant.DUTY_PAGE_PATH + event.dutyId(), event.day());
            // Tell the person the duty names now.
            publishNoticeOfActiveDuty(event, duty, dutyStillActive, noticeText);
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: the request has committed and is not repeated, and a re-throw on the routine
            // executor would reach nobody. Project exceptions are logged here too, because a lost notice must show as
            // an error with its duty and day, and the checks that refuse a notice log only a warning without the day.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER,
                    AgentRunListenerLogConstant.DAY_WITHOUT_RUN_NOTICE_FAILED, failure, event.dutyId(), event.day(),
                    event.noticeId());
        } finally {
            // The executor reuses this thread, so its next task must not log under this notice's context.
            LoggingMdc.clearManagedContext();
        }
    }

    /** Whether the duty is still there and ACTIVE; the log says why any other duty tells nobody. */
    private boolean isDutyStillActive(AgentDutyDayWithoutRunEvent event, Duty duty) {
        // A duty that is gone names nobody, and nobody else is told instead, so only the log shows the missing notice.
        if (duty == null) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER,
                    AgentRunListenerLogConstant.DAY_WITHOUT_RUN_NOTICE_DUTY_GONE, event.dutyId(), event.day(),
                    event.noticeId());
            return false;
        }
        // A duty that was stopped or paused in the meantime is meant to have no runs.
        if (duty.getStatus() != DutyStatus.ACTIVE) {
            loggingService.info(LOG_PREFIX, LogLayer.HANDLER,
                    AgentRunListenerLogConstant.DAY_WITHOUT_RUN_NOTICE_SKIPPED_NOT_ACTIVE, event.dutyId(),
                    event.day(), event.noticeId(), duty.getStatus());
            return false;
        }
        return true;
    }

    /** The web app's origin without a trailing slash, because the page path brings its own. */
    private static String selectWebOrigin(String webUrl) {
        // An origin configured with a slash at its end gives the same link as one without it.
        if (webUrl.endsWith(AgentRunConstant.URL_PATH_SEPARATOR)) {
            return webUrl.substring(0, webUrl.length() - AgentRunConstant.URL_PATH_SEPARATOR.length());
        }
        return webUrl;
    }

    /** Publishes the notice for the named person of a duty that is still active; any other duty tells nobody. */
    private void publishNoticeOfActiveDuty(AgentDutyDayWithoutRunEvent event, Duty duty, boolean dutyStillActive,
                                           String noticeText) {
        // The reason why nobody is told is already in the log.
        if (!dutyStillActive) {
            return;
        }
        applicationEventPublisher.publishEvent(new AgentDutyNoticeRequestedEvent(event.organizationId(),
                event.noticeId(), event.agentUserId(), noticeText, AgentRunConstant.NOTICE_LABEL_NAMED_PERSON,
                duty.getNamedUserId()));
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER,
                AgentRunListenerLogConstant.DAY_WITHOUT_RUN_NOTICE_PUBLISHED, event.dutyId(), event.day(),
                event.noticeId());
    }
}
