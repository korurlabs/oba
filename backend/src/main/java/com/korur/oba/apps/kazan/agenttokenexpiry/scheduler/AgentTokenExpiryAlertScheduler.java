package com.korur.oba.apps.kazan.agenttokenexpiry.scheduler;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.agenttokenexpiry.constant.AgentTokenExpiryAlertConstant;
import com.korur.oba.apps.kazan.agenttokenexpiry.service.AgentTokenExpiryAlertService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.token.entity.ApiToken;
import com.korur.oba.dojo.security.token.service.ApiTokenQueryService;
import com.korur.oba.dojo.time.BusinessCalendar;

import static com.korur.oba.apps.kazan.agenttokenexpiry.constant.scheduler.AgentTokenExpiryAlertSchedulerLogConstant.*;

/**
 * Looks, once a day, for the unrevoked tokens of agents that end within
 * {@link AgentTokenExpiryAlertConstant#ALERT_LEAD}: each agent's own token and the Skills cloud key
 * of each agent. It raises one incident per token through
 * {@link AgentTokenExpiryAlertService#raiseAlert}, so the agent's owner can issue a new token
 * before the agent stops.
 *
 * A token whose incident could not be raised is logged as an error and found again by the next
 * daily run, as long as it has not ended; the other tokens are alerted on regardless. Every
 * instance runs the job: the record per token, written with the ticket, keeps two instances from
 * alerting twice.
 */
@Component
@RequiredArgsConstructor
public class AgentTokenExpiryAlertScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentTokenExpiryAlertScheduler.class);

    private final AgentTokenExpiryAlertService agentTokenExpiryAlertService;
    private final ApiTokenQueryService apiTokenQueryService;
    private final Clock clock;
    private final LoggingService loggingService;

    /**
     * Raises the incidents of the tokens that end within the lead, each in its own transaction.
     */
    @Scheduled(cron = AgentTokenExpiryAlertConstant.RUN_CRON, zone = BusinessCalendar.SCHEDULER_ZONE_ID)
    public void alertEndingTokens() {
        Instant now = clock.instant();
        Instant until = now.plus(AgentTokenExpiryAlertConstant.ALERT_LEAD);
        List<ApiToken> tokens;
        try {
            tokens = apiTokenQueryService.findLiveOfAgentsEndingBetween(now, until);
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a
            // scheduled job has no caller to rethrow to, and the next daily run reads again.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, TOKENS_NOT_READ, e, until);
            return;
        }
        int raised = 0;
        int failed = 0;
        for (ApiToken token : tokens) {
            try {
                if (agentTokenExpiryAlertService.raiseAlert(token)) {
                    raised++;
                }
            } catch (RuntimeException e) {
                failed++;
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a
                // scheduled job has no caller to rethrow to, the other tokens must still be
                // alerted on, and the next daily run finds this token again.
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, TOKEN_FAILED, e, token.getId(),
                        token.getOrganizationId());
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, RUN_COMPLETED, tokens.size(), until, raised, failed);
    }
}
