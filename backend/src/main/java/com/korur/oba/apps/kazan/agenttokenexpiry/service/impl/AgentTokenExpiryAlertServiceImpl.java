package com.korur.oba.apps.kazan.agenttokenexpiry.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agenttokenexpiry.constant.AgentTokenExpiryAlertConstant;
import com.korur.oba.apps.kazan.agenttokenexpiry.repository.AgentTokenExpiryAlertRepository;
import com.korur.oba.apps.kazan.agenttokenexpiry.service.AgentTokenExpiryAlertService;
import com.korur.oba.apps.kazan.alertroute.constant.AlertIncidentConstant;
import com.korur.oba.apps.kazan.alertroute.helper.ObaIncidentReporter;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.token.entity.ApiToken;
import com.korur.oba.dojo.security.token.enums.ApiTokenKind;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.mapper.UserFullNameMapper;
import com.korur.oba.shrine.identity.service.UserQueryService;

import static com.korur.oba.apps.kazan.agenttokenexpiry.constant.service.AgentTokenExpiryAlertServiceLogConstant.*;

/**
 * Implementation of AgentTokenExpiryAlertService.
 *
 * A token's end stops the agent without warning: its session or its runs are refused from that
 * moment. The incident gives the agent's owner the last month to issue a new token. A token is
 * recorded when its incident is raised and never again, so closing the ticket ends the alerts on
 * that token; a new token is a new record, alerted on in its own last month.
 */
@Service
@RequiredArgsConstructor
public class AgentTokenExpiryAlertServiceImpl implements AgentTokenExpiryAlertService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentTokenExpiryAlertServiceImpl.class);

    private final AgentTokenExpiryAlertRepository agentTokenExpiryAlertRepository;
    private final UserQueryService userQueryService;
    private final ObaIncidentReporter obaIncidentReporter;
    private final LoggingService loggingService;

    /**
     * Records the token first, so a second instance waits on the record before it reads anything,
     * and a report that fails rolls the record back.
     */
    @Override
    @Transactional
    public boolean raiseAlert(ApiToken token) {
        int recorded = agentTokenExpiryAlertRepository.insertIfAbsent(token.getId(), token.getOrganizationId());
        if (recorded == 0) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, TOKEN_ALREADY_ALERTED, token.getId(), token.getUserId());
            return false;
        }
        User agent = userQueryService.getUserEntityById(token.getUserId());
        IncidentOutcome outcome = obaIncidentReporter.report(token.getOrganizationId(),
                AgentTokenExpiryAlertConstant.INCIDENT_SYSTEM, toIncidentReport(token, agent, ownerName(agent)));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, TOKEN_ENDING, token.getId(), token.getKind(),
                agent.getId(), token.getOrganizationId(), token.getExpiresAt(), outcome);
        return true;
    }

    /**
     * The name of the person who answers for the agent, or {@link AgentTokenExpiryAlertConstant#NO_OWNER}
     * for an agent registered before owners existed or whose owner is no longer a user.
     */
    private String ownerName(User agent) {
        UUID ownerUserId = agent.getAgentDetail() == null ? null : agent.getAgentDetail().getOwnerUserId();
        if (ownerUserId == null) {
            return AgentTokenExpiryAlertConstant.NO_OWNER;
        }
        List<User> owners = userQueryService.getUserEntitiesByIds(List.of(ownerUserId));
        return owners.isEmpty()
                ? AgentTokenExpiryAlertConstant.NO_OWNER
                : UserFullNameMapper.toUserFullName(owners.getFirst());
    }

    private static IncidentReport toIncidentReport(ApiToken token, User agent, String ownerName) {
        String agentName = UserFullNameMapper.toUserFullName(agent);
        boolean cloudKey = isCloudKey(token.getKind());
        String key = AgentTokenExpiryAlertConstant.INCIDENT_KEY_PREFIX + token.getId();
        String title = (cloudKey ? AgentTokenExpiryAlertConstant.TITLE_CLOUD_KEY_PREFIX
                : AgentTokenExpiryAlertConstant.TITLE_TOKEN_PREFIX)
                + agentName
                + AgentTokenExpiryAlertConstant.TITLE_ENDS_ON
                + LocalDate.ofInstant(token.getExpiresAt(), ZoneOffset.UTC);
        String description = (cloudKey ? AgentTokenExpiryAlertConstant.DESCRIPTION_CLOUD_KEY_INTRO
                : AgentTokenExpiryAlertConstant.DESCRIPTION_TOKEN_INTRO)
                + AgentTokenExpiryAlertConstant.SECTION_BREAK
                + AgentTokenExpiryAlertConstant.LABEL_AGENT + agentName
                + AgentTokenExpiryAlertConstant.LINE_BREAK
                + AgentTokenExpiryAlertConstant.LABEL_OWNER + ownerName
                + AgentTokenExpiryAlertConstant.LINE_BREAK
                + AgentTokenExpiryAlertConstant.LABEL_TOKEN + token.getTokenPrefix()
                + AgentTokenExpiryAlertConstant.TOKEN_PREFIX_ELLIPSIS
                + AgentTokenExpiryAlertConstant.LINE_BREAK
                + AgentTokenExpiryAlertConstant.LABEL_ENDS_AT + token.getExpiresAt()
                + AgentTokenExpiryAlertConstant.SECTION_BREAK
                + (cloudKey ? AgentTokenExpiryAlertConstant.DESCRIPTION_CLOUD_KEY_ACTION
                : AgentTokenExpiryAlertConstant.DESCRIPTION_TOKEN_ACTION);
        return new IncidentReport(key, cut(title, AlertIncidentConstant.TITLE_MAX_LENGTH),
                cut(description, AlertIncidentConstant.DESCRIPTION_MAX_LENGTH));
    }

    /**
     * Tells the agent's Skills cloud key, a machine token whose user is the agent, from the agent's
     * own token. Every kind is named, so a new kind fails to compile here until its text exists.
     */
    private static boolean isCloudKey(ApiTokenKind kind) {
        return switch (kind) {
            case SKILLS_MACHINE -> true;
            case AGENT -> false;
        };
    }

    private static String cut(String text, int maxLength) {
        return text.length() > maxLength ? text.substring(0, maxLength) : text;
    }
}
