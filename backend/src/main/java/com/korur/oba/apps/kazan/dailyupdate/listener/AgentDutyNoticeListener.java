package com.korur.oba.apps.kazan.dailyupdate.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import static com.korur.oba.apps.kazan.dailyupdate.constant.listener.AgentDutyNoticeListenerLogConstant.*;

import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateService;
import com.korur.oba.apps.kazan.dailyupdate.validator.DailyUpdateValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.event.AgentDutyNoticeRequestedEvent;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Posts the notice an {@link AgentDutyNoticeRequestedEvent} asks for, in the agent's own name, so that the person
 * named for a duty hears about it.
 *
 * Bigger picture:
 * The server posts the notice, so no request passes
 * {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor} for it.
 * {@link DailyUpdateValidator#ensureAgentMayPost} makes the checks that interceptor makes of a person first, so
 * an agent that is gone or may no longer write in Kazan posts nothing.
 *
 * The listener runs synchronously, inside the publisher's call, and catches nothing: only the publisher knows
 * what the notice is about, so it must learn when nobody was told and decide what that means. A listener that
 * waited for a commit would never run for a publisher without a transaction.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-30
 */
@Component
@RequiredArgsConstructor
public class AgentDutyNoticeListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentDutyNoticeListener.class);

    private final DailyUpdateValidator dailyUpdateValidator;
    private final DailyUpdateService dailyUpdateService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Posts the notice in the agent's name.
     *
     * Bigger picture:
     * A refusal by {@link DailyUpdateValidator#ensureAgentMayPost} or
     * {@link DailyUpdateService#postAgentDutyNotice}, and any other error, reaches the publisher.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-30
     * @param event the notice's id, the agent, the text and the person to name
     */
    @EventListener
    public void onAgentDutyNoticeRequested(AgentDutyNoticeRequestedEvent event) {
        // Record which agent must tell whom in which notice, so one that never shows can be traced.
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, AGENT_DUTY_NOTICE_REQUESTED, event.agentUserId(),
                event.noticeId(), event.recipientUserId());
        // The notice is posted in the agent's name, so the agent must pass every check a person's post passes.
        User agent = dailyUpdateValidator.ensureAgentMayPost(event.organizationId(), event.agentUserId());
        // Post the notice under the agent's message of the day, once per notice id, and mention the named person.
        dailyUpdateService.postAgentDutyNotice(agent, event.organizationId(), event.noticeId(), event.text(),
                event.recipientLabel(), event.recipientUserId());
        // Record that the notice was handled; the service logs the reply that carries it.
        loggingService.observe(LOG_PREFIX, LogLayer.HANDLER, AGENT_DUTY_NOTICE_HANDLED, event.agentUserId(),
                event.noticeId());
    }
}
