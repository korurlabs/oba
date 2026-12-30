package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.helper.AgentDutyRunNoticeRequesterLogConstant;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentDutyRunFailure;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.event.AgentDutyDayWithoutRunEvent;
import com.korur.oba.apps.skills.agentwork.event.AgentDutyRunFailedEvent;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Asks for the notices that tell the person named for a duty that a run of the duty failed, or that the duty had no
 * run on a day.
 *
 * Bigger picture:
 * It only publishes an {@link AgentDutyRunFailedEvent} or an {@link AgentDutyDayWithoutRunEvent}, which is handled
 * after the commit. It reads nothing and takes no lock, so the caller's transaction holds its locks no longer because
 * of the notice.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-30
 */
@Component
@RequiredArgsConstructor
public class AgentDutyRunNoticeRequester {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentDutyRunNoticeRequester.class);

    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Asks for the notice of a failed duty run. A run of any other kind has no duty, so nothing happens for it.
     *
     * Bigger picture:
     * A caller calls it inside the transaction that ends the run, and only after the conditional update ended it, so
     * the end that wins asks once. A cancel never calls it, because a cancelled run is no failure.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param run     the run that was ended
     * @param failure how the run failed
     */
    public void requestNoticeOfDutyRun(AgentRun run, AgentDutyRunFailure failure) {
        // Record which run asks and how it failed, so a notice that never arrived can be traced.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AgentDutyRunNoticeRequesterLogConstant.REQUESTING_NOTICE,
                run.getId(), run.getDutyId(), failure);
        // Ask for the notice after the commit; only a run that works for a duty has a named person to tell.
        boolean noticeRequested = publishTheFailureOfTheDutyRun(run, failure);
        // Record whether a notice was asked for, so a run on a ticket that got none is explained.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                AgentDutyRunNoticeRequesterLogConstant.NOTICE_REQUEST_HANDLED, run.getId(), run.getDutyId(), failure,
                noticeRequested);
    }

    /**
     * Purpose:
     * Asks for the notice that a duty had no run on a day.
     *
     * Bigger picture:
     * The caller needs an open transaction: without one the event is dropped without an error, and nobody is told. Each
     * call asks for a new notice, also for the same duty and day, so the caller must ask only once per day.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @param duty the duty that had no run
     * @param day  the calendar day in UTC without a run
     */
    public void requestNoticeOfDayWithoutRun(Duty duty, LocalDate day) {
        // Record which duty and day the notice is asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                AgentDutyRunNoticeRequesterLogConstant.REQUESTING_NOTICE_OF_DAY_WITHOUT_RUN, duty.getId(), day);
        // Give this request its own id, so a request that is handled twice still gives one notice.
        UUID noticeId = UUID.randomUUID();
        // Ask for the notice after the commit, so a day that is rolled back tells nobody.
        applicationEventPublisher.publishEvent(new AgentDutyDayWithoutRunEvent(duty.getOrganizationId(), noticeId,
                duty.getId(), duty.getAgentUserId(), day));
        // This line still names the duty and the day when the notice itself is lost after the commit.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER,
                AgentDutyRunNoticeRequesterLogConstant.NOTICE_OF_DAY_WITHOUT_RUN_REQUESTED, duty.getId(), day,
                noticeId);
    }

    /**
     * Publishes the {@link AgentDutyRunFailedEvent} of a run that works for a duty; a run of any other kind has no
     * named person to tell.
     *
     * @return whether the notice was asked for
     */
    private boolean publishTheFailureOfTheDutyRun(AgentRun run, AgentDutyRunFailure failure) {
        // Only a duty names a person to tell; a run on a ticket reports on its ticket.
        if (run.getKind() != AgentRunKind.DUTY) {
            return false;
        }
        applicationEventPublisher.publishEvent(new AgentDutyRunFailedEvent(run.getOrganizationId(), run.getId(),
                run.getDutyId(), run.getAgentUserId(), failure));
        // This line still names the run when the notice itself is lost after the commit.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AgentDutyRunNoticeRequesterLogConstant.NOTICE_REQUESTED,
                run.getId(), run.getDutyId(), failure);
        return true;
    }
}
