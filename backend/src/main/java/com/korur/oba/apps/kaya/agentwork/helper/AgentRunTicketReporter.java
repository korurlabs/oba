package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.helper.AgentRunTicketReporterLogConstant;
import com.korur.oba.apps.kaya.delivery.DeliveryProposalProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.event.AgentTicketUpdateRequestedEvent;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Decides what an agent's run and its pull request report on the ticket, a comment and a status move, both
 * in the agent's name because a comment needs a user as its author and the run is the agent's, and asks the
 * ticket app to write them with an {@link AgentTicketUpdateRequestedEvent}. The ticket app writes inside the
 * caller's transaction, so a change that rolls back takes its report with it.
 */
@Component
@RequiredArgsConstructor
public class AgentRunTicketReporter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunTicketReporter.class);

    private final UserQueryService userQueryService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final DeliveryProposalProperties deliveryProposalProperties;
    private final LoggingService loggingService;

    /**
     * Comments on a ticket in the agent's name. A run whose ticket was deleted, or an agent that left the
     * organization, gets no comment, and the skip is logged; the ticket app skips a ticket deleted since.
     *
     * @param organizationId organization of the run
     * @param agentUserId    the agent
     * @param ticketId       the ticket, nullable once it was deleted
     * @param text           the comment
     */
    public void comment(UUID organizationId, UUID agentUserId, UUID ticketId, String text) {
        if (ticketId == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER,
                    AgentRunTicketReporterLogConstant.COMMENT_SKIPPED_TICKET_GONE, null, agentUserId);
            return;
        }
        if (!isAgentOf(organizationId, agentUserId, ticketId)) {
            return;
        }
        applicationEventPublisher.publishEvent(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                agentUserId, text, null, Set.of()));
    }

    /**
     * Moves a ticket in the agent's name, only from one of the given stages, so a person's later move is never
     * undone.
     *
     * @param organizationId organization of the run
     * @param ticketId       the ticket, nullable once it was deleted
     * @param agentUserId    the agent
     * @param fromStages     the stages the ticket may be in for the move
     * @param targetStage    the stage to move to; DONE only for a merged pull request or when a DRILL run
     *                       finishes its drill ticket
     */
    public void move(UUID organizationId, UUID ticketId, UUID agentUserId, Set<AgentTicketStage> fromStages,
                     AgentTicketStage targetStage) {
        if (ticketId != null) {
            applicationEventPublisher.publishEvent(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                    agentUserId, null, targetStage, fromStages));
        }
    }

    /**
     * Reports a run that ended without its result: the ticket goes back to TODO and the comment names what
     * happened. The assignment stays. An agent that left the organization still moves the ticket back, so the
     * ticket does not stay in progress, but writes no comment.
     *
     * @param organizationId organization of the run
     * @param agentUserId    the agent
     * @param ticketId       the ticket, nullable once it was deleted
     * @param text           the comment
     */
    public void reportEnd(UUID organizationId, UUID agentUserId, UUID ticketId, String text) {
        if (ticketId == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER,
                    AgentRunTicketReporterLogConstant.COMMENT_SKIPPED_TICKET_GONE, null, agentUserId);
            return;
        }
        String comment = isAgentOf(organizationId, agentUserId, ticketId) ? text : null;
        applicationEventPublisher.publishEvent(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                agentUserId, comment, AgentTicketStage.TODO, AgentRunConstant.STATUSES_RESET_ON_FAILURE));
    }

    /**
     * The absolute link of the Kaya page with the ticket's agent runs, where a person starts a new plan run.
     *
     * @param boardId  the ticket's board
     * @param ticketId the ticket
     * @return the page's URL under the web app's origin
     */
    public String ticketRunsUrl(UUID boardId, UUID ticketId) {
        String webUrl = deliveryProposalProperties.webUrl();
        String origin = webUrl.endsWith(AgentRunConstant.URL_PATH_SEPARATOR)
                ? webUrl.substring(0, webUrl.length() - AgentRunConstant.URL_PATH_SEPARATOR.length())
                : webUrl;
        return origin + String.format(AgentRunConstant.TICKET_RUNS_PAGE_PATH, boardId, ticketId);
    }

    private boolean isAgentOf(UUID organizationId, UUID agentUserId, UUID ticketId) {
        if (userQueryService.findAgent(organizationId, agentUserId).isPresent()) {
            return true;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.HELPER,
                AgentRunTicketReporterLogConstant.COMMENT_SKIPPED_AGENT_GONE, ticketId, agentUserId);
        return false;
    }
}
